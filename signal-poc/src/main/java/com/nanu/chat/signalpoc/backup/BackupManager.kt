package com.nanu.chat.signalpoc.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import com.nanu.chat.signalpoc.data.ChatDatabaseFactory
import com.nanu.chat.signalpoc.net.ApiClient
import com.nanu.chat.signalpoc.store.KeystorePassphraseProvider
import com.nanu.chat.signalpoc.store.SignalProtocolDatabaseFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted conversation backup and restore.
 *
 * ## Why a password and not the device Keystore
 * Both SQLCipher databases are encrypted with a random passphrase that the
 * Android Keystore wraps. The Keystore key survives app *updates* but is
 * destroyed by an uninstall or "clear data". A backup that only copied the raw
 * database files would therefore be unreadable after a reinstall — exactly the
 * case a backup must survive. The bundle therefore carries the raw SQLCipher
 * passphrase and is itself encrypted with a key derived from the account
 * password, which the user always has.
 *
 * ## On-disk envelope (`NBE1`)
 * ```
 * magic      4 bytes  "NBE1"
 * version    1 byte
 * kdf        1 byte   1 = PBKDF2-HMAC-SHA256, 2 = PBKDF2-HMAC-SHA1
 * iterations 4 bytes  big-endian
 * saltLen    1 byte
 * salt       saltLen bytes
 * nonceLen   1 byte
 * nonce      nonceLen bytes
 * ciphertext AES-256-GCM(plaintext bundle), tag appended
 * ```
 *
 * ## Plaintext bundle (`NBK1`)
 * ```
 * magic       4 bytes "NBK1"
 * version     1 byte
 * passLen     1 byte
 * passphrase  passLen bytes (raw SQLCipher passphrase)
 * fileCount   2 bytes
 * per file:  nameLen(2) name dataLen(4) data
 * ```
 */
class BackupManager(
    context: Context,
    /** Best-effort WAL flush before copying; supplied by AppContainer. */
    private val checkpoint: () -> Unit = {}
) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class BackupResult(
        val file: File,
        val backupId: String,
        val timestamp: Long,
        val size: Long,
        /** True when a user-visible copy exists in Download/NanuChat Backups. */
        val exported: Boolean = false,
        /** True when the encrypted copy reached the server. */
        val uploaded: Boolean = false
    )

    // ---------------------------------------------------------------------
    // Backup creation
    // ---------------------------------------------------------------------

    /**
     * Creates one encrypted backup in `filesDir/backups`.
     *
     * @param password when null the cached derived key from a previous login is
     * used, which is what lets the daily worker run without user input.
     * @return the written file, or null when no key is available or an error
     * occurred.
     */
    fun createBackup(password: String? = null): BackupResult? {
        return try {
            val key = if (password != null) {
                deriveKey(password, localSalt(), localIterations(), KDF_SHA256)
            } else {
                loadCachedKey() ?: run {
                    Log.w(TAG, "No backup key cached; skipping backup until the next sign-in")
                    return null
                }
            }

            checkpoint()

            val bundle = buildBundle()
            val envelope = encryptEnvelope(bundle, key, localSalt(), localIterations(), KDF_SHA256)

            val dir = backupDir().apply { mkdirs() }
            val now = System.currentTimeMillis()
            val deviceShort = deviceTag()
            val backupId = sanitize("$deviceShort-$now")
            // One backup file per install: a new backup replaces the previous
            // one instead of piling timestamped copies up on disk.
            val file = File(dir, BACKUP_FILE_NAME)
            file.writeBytes(envelope)

            pruneLegacyBackups()
            Log.d(TAG, "Backup written: ${file.name} (${envelope.size} bytes)")
            BackupResult(file, backupId, now / 1000, envelope.size.toLong())
        } catch (t: Throwable) {
            Log.e(TAG, "Backup failed", t)
            null
        }
    }

    /** Newest local backup on disk, or null before the first one. */
    fun latestLocalBackup(): File? = runCatching {
        val dir = backupDir()
        // The current backup is a single, fixed-name file. Older builds wrote
        // timestamped copies; keep reading those until a new backup replaces them.
        File(dir, BACKUP_FILE_NAME).takeIf { it.isFile }
            ?: dir.listFiles { file ->
                file.isFile &&
                    file.name.startsWith(FILE_PREFIX) &&
                    file.name.endsWith(FILE_SUFFIX)
            }?.maxByOrNull { it.lastModified() }
    }.getOrNull()

    /**
     * The public folder that holds the single, user-visible backup file, i.e.
     * `Download/NanuChat Backups`. Mirrors the dedicated folders used for
     * received media so the backup does not sit loose among other downloads.
     */
    @Suppress("DEPRECATION")
    fun backupFolder(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        BACKUP_FOLDER
    )

    /** Creates the public backup folder where the platform allows it (API < 29). */
    fun ensureBackupFolder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        runCatching { backupFolder().mkdirs() }
    }

    /**
     * SAF document URI for [backupFolder], so "Restore backup" opens the system
     * picker already inside the folder instead of making the user navigate.
     */
    fun backupFolderDocumentUri(): Uri = Uri.parse(
        "content://com.android.externalstorage.documents/document/" +
            Uri.encode("primary:Download/$BACKUP_FOLDER")
    )

    /**
     * Caches the derived key so the daily worker can back up without the
     * password. Called after a successful sign-in. The key is wrapped by a
     * non-exportable Keystore key; the password itself is never stored.
     */
    fun cacheKeyFromPassword(password: String) {
        try {
            val key = deriveKey(password, localSalt(), localIterations(), KDF_SHA256)
            prefs.edit()
                .putString(KEY_WRAPPED_KEY, Base64.encodeToString(wrapKey(key), Base64.NO_WRAP))
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not cache backup key", t)
        }
    }

    fun hasCachedKey(): Boolean = prefs.contains(KEY_WRAPPED_KEY)

    /** Drops the cached backup key (secondary devices never own backups). */
    fun clearCachedKey() {
        if (prefs.contains(KEY_WRAPPED_KEY)) {
            prefs.edit().remove(KEY_WRAPPED_KEY).apply()
        }
    }

    /** Uploads an already-encrypted backup to the server. Best effort. */
    fun syncToServer(api: ApiClient, result: BackupResult, deviceId: String) {
        api.uploadBackup(result.file, result.backupId, deviceId, result.timestamp)
    }

    /**
     * Publishes the encrypted backup in the dedicated `Download/NanuChat
     * Backups` folder. The folder always holds exactly one file
     * ([BACKUP_FILE_NAME]); a newer backup replaces the previous copy.
     *
     * @return true when the copy was written.
     */
    fun exportToDownloads(file: File): Boolean {
        val written = writeBackupCopy { out ->
            file.inputStream().use { it.copyTo(out) }
        }
        if (!written) Log.w(TAG, "Could not export backup to $BACKUP_FOLDER")
        return written
    }

    /**
     * Writes a server-downloaded backup as the single copy in
     * `Download/NanuChat Backups`, replacing any previous one. Returns the file
     * name on success, null on failure.
     */
    fun exportBytesToDownloads(bytes: ByteArray): String? {
        val written = writeBackupCopy { it.write(bytes) }
        if (!written) {
            Log.w(TAG, "Could not write $BACKUP_FILE_NAME to $BACKUP_FOLDER")
            return null
        }
        return BACKUP_FILE_NAME
    }

    /**
     * Writes [BACKUP_FILE_NAME] into the public backup folder, removing any
     * earlier copy first so the folder never accumulates duplicates (MediaStore
     * would otherwise rename a second file to "name (1)").
     */
    private fun writeBackupCopy(write: (java.io.OutputStream) -> Unit): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = appContext.contentResolver
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val relative = "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER/"
                resolver.delete(
                    collection,
                    "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
                        "${MediaStore.Downloads.RELATIVE_PATH} = ?",
                    arrayOf(BACKUP_FILE_NAME, relative)
                )
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, BACKUP_FILE_NAME)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, relative)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values) ?: return@runCatching false
                val copied = runCatching {
                    resolver.openOutputStream(uri)?.use(write) ?: error("no output stream")
                }.isSuccess
                if (!copied) {
                    resolver.delete(uri, null, null)
                    return@runCatching false
                }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null
                )
                pruneLegacyExports()
                true
            }.getOrElse {
                Log.w(TAG, "Could not write backup to $BACKUP_FOLDER", it)
                false
            }
        } else {
            runCatching {
                val dir = backupFolder()
                if (!dir.isDirectory && !dir.mkdirs()) return@runCatching false
                File(dir, BACKUP_FILE_NAME).outputStream().use(write)
                true
            }.getOrElse {
                Log.w(TAG, "Could not write backup to $BACKUP_FOLDER", it)
                false
            }
        }

    /** Creates a backup and, when signed in, uploads it. Used by the worker. */
    fun createAndSync(api: ApiClient, deviceId: String): BackupResult? {
        val result = createBackup() ?: return null
        val exported = exportToDownloads(result.file)
        var uploaded = false
        if (api.hasSession()) {
            uploaded = runCatching { syncToServer(api, result, deviceId) }
                .onFailure { Log.w(TAG, "Server backup upload failed", it) }
                .isSuccess
        }
        return result.copy(exported = exported, uploaded = uploaded)
    }

    // ---------------------------------------------------------------------
    // Restore
    // ---------------------------------------------------------------------

    /**
     * Decrypts a backup and stages its databases for the next app start.
     *
     * The file swap is deferred to [applyPendingRestoreIfAny] because the live
     * Room/SQLCipher handles cannot be safely replaced underneath a running
     * process. Staging here means the caller can restart the app immediately.
     *
     * @return true when the backup decrypted and staged successfully.
     */
    fun stageRestore(envelope: ByteArray, password: String): Boolean {
        return try {
            val plaintext = decryptEnvelope(envelope, password)
            val parsed = parseBundle(plaintext)

            val staging = stagingDir().apply { deleteRecursively(); mkdirs() }
            parsed.files.forEach { (name, data) ->
                require(isAllowedDbFile(name)) { "Unexpected file in backup: $name" }
                File(staging, name).writeBytes(data)
            }
            File(staging, PASSPHRASE_FILE).writeBytes(parsed.passphrase)
            // Commit synchronously: the caller restarts the process right
            // after this returns, so an async apply() could be lost before it
            // reaches disk and the pending restore would never run.
            if (!prefs.edit().putBoolean(KEY_PENDING_RESTORE, true).commit()) {
                Log.e(TAG, "Could not persist pending restore flag")
                return false
            }
            Log.d(TAG, "Backup staged: ${parsed.files.size} files")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Restore staging failed", t)
            false
        }
    }

    /**
     * Applies a staged restore. MUST run before any database is opened, i.e. at
     * the very start of [android.app.Application.onCreate].
     *
     * @return true when files were replaced and a restart of the UI is required.
     */
    fun applyPendingRestoreIfAny(): Boolean {
        if (!prefs.getBoolean(KEY_PENDING_RESTORE, false)) return false
        return try {
            val staging = stagingDir()
            val passFile = File(staging, PASSPHRASE_FILE)
            require(passFile.exists()) { "Staged passphrase missing" }
            val passphrase = passFile.readBytes()

            // Replace the Keystore-wrapped passphrase before the files are
            // moved, so the restored databases open with their original key.
            KeystorePassphraseProvider(appContext).importPassphrase(passphrase)

            val dbDir = appContext.getDatabasePath(ChatDatabaseFactory.DATABASE_NAME).parentFile
                ?: error("Database directory unavailable")
            dbDir.mkdirs()

            staging.listFiles()?.forEach { staged ->
                if (staged.name == PASSPHRASE_FILE) return@forEach
                require(isAllowedDbFile(staged.name)) { "Unexpected staged file: ${staged.name}" }
                // Remove any live journal files that are not part of the backup
                // so SQLite does not try to replay a stale WAL over new pages.
                File(dbDir, staged.name).delete()
                staged.copyTo(File(dbDir, staged.name), overwrite = true)
            }

            // Drop journals the backup did not contain.
            listOf(
                SignalProtocolDatabaseFactory.DATABASE_NAME,
                ChatDatabaseFactory.DATABASE_NAME
            ).forEach { base ->
                listOf("$base-wal", "$base-shm").forEach { journal ->
                    if (!File(staging, journal).exists()) File(dbDir, journal).delete()
                }
            }

            staging.deleteRecursively()
            prefs.edit().putBoolean(KEY_PENDING_RESTORE, false).commit()
            Log.d(TAG, "Pending restore applied")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Pending restore failed", t)
            prefs.edit().putBoolean(KEY_PENDING_RESTORE, false).commit()
            false
        }
    }

    fun hasPendingRestore(): Boolean = prefs.getBoolean(KEY_PENDING_RESTORE, false)

    // ---------------------------------------------------------------------
    // Bundle / envelope encoding
    // ---------------------------------------------------------------------

    private fun buildBundle(): ByteArray {
        val dbDir = appContext.getDatabasePath(ChatDatabaseFactory.DATABASE_NAME).parentFile
            ?: error("Database directory unavailable")

        val passphrase = KeystorePassphraseProvider(appContext).getOrCreatePassphrase()

        val files = dbFileNames()
            .map { File(dbDir, it) }
            .filter { it.exists() && it.isFile && it.length() > 0 }
        require(files.isNotEmpty()) { "No database files to back up" }

        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            data.write(BUNDLE_MAGIC)
            data.writeByte(BUNDLE_VERSION)
            data.writeByte(passphrase.size)
            data.write(passphrase)
            data.writeShort(files.size)
            files.forEach { file ->
                val name = file.name.toByteArray(Charsets.UTF_8)
                val bytes = file.readBytes()
                data.writeShort(name.size)
                data.write(name)
                data.writeInt(bytes.size)
                data.write(bytes)
            }
        }
        return out.toByteArray()
    }

    private data class ParsedBundle(val passphrase: ByteArray, val files: Map<String, ByteArray>)

    private fun parseBundle(bytes: ByteArray): ParsedBundle {
        DataInputStream(ByteArrayInputStream(bytes)).use { data ->
            val magic = ByteArray(4).also { data.readFully(it) }
            require(magic.contentEquals(BUNDLE_MAGIC)) { "Not a NanuChat backup bundle" }
            val version = data.readByte().toInt()
            require(version == BUNDLE_VERSION) { "Unsupported backup version $version" }

            val passLen = data.readUnsignedByte()
            val passphrase = ByteArray(passLen).also { data.readFully(it) }

            val count = data.readUnsignedShort()
            val files = LinkedHashMap<String, ByteArray>(count)
            repeat(count) {
                val nameLen = data.readUnsignedShort()
                val name = ByteArray(nameLen).also { data.readFully(it) }.toString(Charsets.UTF_8)
                val dataLen = data.readInt()
                require(dataLen in 0..MAX_FILE_BYTES) { "Backup file too large: $dataLen" }
                val content = ByteArray(dataLen).also { data.readFully(it) }
                files[name] = content
            }
            return ParsedBundle(passphrase, files)
        }
    }

    private fun encryptEnvelope(
        plaintext: ByteArray,
        key: ByteArray,
        salt: ByteArray,
        iterations: Int,
        kdf: Int
    ): ByteArray {
        val nonce = ByteArray(NONCE_SIZE).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, nonce)
        )
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            data.write(ENVELOPE_MAGIC)
            data.writeByte(ENVELOPE_VERSION)
            data.writeByte(kdf)
            data.writeInt(iterations)
            data.writeByte(salt.size)
            data.write(salt)
            data.writeByte(nonce.size)
            data.write(nonce)
            data.write(ciphertext)
        }
        return out.toByteArray()
    }

    private fun decryptEnvelope(envelope: ByteArray, password: String): ByteArray {
        DataInputStream(ByteArrayInputStream(envelope)).use { data ->
            val magic = ByteArray(4).also { data.readFully(it) }
            require(magic.contentEquals(ENVELOPE_MAGIC)) { "Not a NanuChat backup file" }
            val version = data.readByte().toInt()
            require(version == ENVELOPE_VERSION) { "Unsupported backup file version $version" }
            val kdf = data.readUnsignedByte()
            val iterations = data.readInt()
            require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Invalid KDF iterations" }

            val saltLen = data.readUnsignedByte()
            val salt = ByteArray(saltLen).also { data.readFully(it) }
            val nonceLen = data.readUnsignedByte()
            val nonce = ByteArray(nonceLen).also { data.readFully(it) }

            val ciphertext = data.readBytes()
            val key = deriveKey(password, salt, iterations, kdf)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, nonce)
            )
            return cipher.doFinal(ciphertext)
        }
    }

    // ---------------------------------------------------------------------
    // Key derivation + Keystore wrapping
    // ---------------------------------------------------------------------

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int, kdf: Int): ByteArray {
        val algorithm = if (kdf == KDF_SHA1) "PBKDF2WithHmacSHA1" else "PBKDF2WithHmacSHA256"
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun localSalt(): ByteArray {
        prefs.getString(KEY_SALT, null)?.let {
            return Base64.decode(it, Base64.NO_WRAP)
        }
        val salt = ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP)).apply()
        return salt
    }

    private fun localIterations(): Int = prefs.getInt(KEY_ITERATIONS, DEFAULT_ITERATIONS)

    private fun loadCachedKey(): ByteArray? {
        val stored = prefs.getString(KEY_WRAPPED_KEY, null) ?: return null
        return runCatching { unwrapKey(Base64.decode(stored, Base64.NO_WRAP)) }
            .onFailure { Log.w(TAG, "Cached backup key unreadable", it) }
            .getOrNull()
    }

    private fun wrapKey(key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, backupWrappingKey())
        val iv = cipher.iv
        return iv + cipher.doFinal(key)
    }

    private fun unwrapKey(sealed: ByteArray): ByteArray {
        require(sealed.size > GCM_IV_SIZE) { "Corrupt wrapped backup key" }
        val iv = sealed.copyOfRange(0, GCM_IV_SIZE)
        val ciphertext = sealed.copyOfRange(GCM_IV_SIZE, sealed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, backupWrappingKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun backupWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getEntry(WRAP_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance("AES", ANDROID_KEY_STORE)
        generator.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                WRAP_KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    // ---------------------------------------------------------------------
    // Files / retention
    // ---------------------------------------------------------------------

    private fun backupDir(): File = File(appContext.filesDir, BACKUP_DIR)

    private fun stagingDir(): File = File(appContext.filesDir, STAGING_DIR)

    private fun dbFileNames(): List<String> = listOf(
        SignalProtocolDatabaseFactory.DATABASE_NAME,
        "${SignalProtocolDatabaseFactory.DATABASE_NAME}-wal",
        "${SignalProtocolDatabaseFactory.DATABASE_NAME}-shm",
        ChatDatabaseFactory.DATABASE_NAME,
        "${ChatDatabaseFactory.DATABASE_NAME}-wal",
        "${ChatDatabaseFactory.DATABASE_NAME}-shm"
    )

    private fun isAllowedDbFile(name: String): Boolean = name in dbFileNames()

    /**
     * Deletes timestamped backups written by older builds, and any stray copies
     * that are not the current [BACKUP_FILE_NAME], so the folder keeps exactly
     * one backup.
     */
    private fun pruneLegacyBackups() {
        backupDir()
            .listFiles { f -> f.isFile && f.name != BACKUP_FILE_NAME }
            ?.forEach { runCatching { it.delete() } }
    }

    /**
     * Removes the timestamped copies older builds exported into
     * `Download/NanuChat`, so the user is left with a single backup in the
     * dedicated folder. Rows are matched by owning package, so another NanuChat
     * flavour sharing that folder is not affected.
     */
    private fun pruneLegacyExports() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            appContext.contentResolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND " +
                    "${MediaStore.Downloads.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
                arrayOf(
                    "$FILE_PREFIX%$FILE_SUFFIX",
                    "${Environment.DIRECTORY_DOWNLOADS}/NanuChat/",
                    appContext.packageName
                )
            )
        }.onFailure { Log.w(TAG, "could not prune legacy backup copies", it) }
    }

    /** Short, filename-safe tag for this install used inside backup ids. */
    private fun deviceTag(): String {
        val deviceId = com.nanu.chat.signalpoc.DeviceIdentity.of(appContext)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(deviceId.toByteArray(Charsets.UTF_8))
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    private fun sanitize(value: String): String {
        val cleaned = value.map { c ->
            if (c.isLetterOrDigit() || c == '-' || c == '_') c else '_'
        }.joinToString("")
        return cleaned.take(128).ifEmpty { "backup" }
    }

    companion object {
        private const val TAG = "BackupManager"

        private val BUNDLE_MAGIC = "NBK1".toByteArray(Charsets.US_ASCII)
        private val ENVELOPE_MAGIC = "NBE1".toByteArray(Charsets.US_ASCII)
        private const val BUNDLE_VERSION = 1
        private const val ENVELOPE_VERSION = 1

        private const val KDF_SHA256 = 1
        private const val KDF_SHA1 = 2
        private const val DEFAULT_ITERATIONS = 210_000
        private const val MIN_ITERATIONS = 10_000
        private const val MAX_ITERATIONS = 5_000_000

        private const val SALT_SIZE = 16
        private const val NONCE_SIZE = 12
        private const val GCM_IV_SIZE = 12
        private const val GCM_TAG_BITS = 128
        private const val KEY_BITS = 256
        private const val MAX_FILE_BYTES = 512 * 1024 * 1024

        private const val BACKUP_DIR = "backups"
        private const val STAGING_DIR = "restore_staging"

        /** Public folder (inside Downloads) that holds the single backup file. */
        private const val BACKUP_FOLDER = "NanuChat Backups"

        /** Name of the one user-visible backup file; rewritten on every backup. */
        private const val BACKUP_FILE_NAME = "nanuchat-backup.enc"

        private const val FILE_PREFIX = "nanuchat-backup-"
        private const val FILE_SUFFIX = ".enc"
        private const val PASSPHRASE_FILE = "passphrase.bin"

        private const val PREFS = "nanuchat_prefs"
        private const val KEY_SALT = "backup_salt"
        private const val KEY_ITERATIONS = "backup_iterations"
        private const val KEY_WRAPPED_KEY = "backup_key_wrapped"
        private const val KEY_PENDING_RESTORE = "pending_restore"

        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val WRAP_KEY_ALIAS = "nanuchat_backup_key_wrap"
    }
}
