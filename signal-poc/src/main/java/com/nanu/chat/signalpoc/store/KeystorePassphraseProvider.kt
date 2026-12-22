package com.nanu.chat.signalpoc.store

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Provides the SQLCipher passphrase, protected by the Android Keystore.
 *
 * Design (per ARCHITECTURE.md §9.1):
 *  - A 32-byte random passphrase is generated once with a CSPRNG.
 *  - The raw passphrase never leaves process memory: it is AES-GCM-encrypted
 *    with a non-extractable Keystore key and the ciphertext is stored in
 *    private app storage. The Keystore key itself never stores the passphrase.
 *  - Release builds should add `setUserAuthenticationRequired(true)` +
 *    `setInvalidatedByBiometricEnrollment(true)` (documented consequence:
 *    biometric re-enrollment permanently invalidates the database). The POC
 *    keeps authentication-free keys so instrumentation can reopen the store
 *    without a UI gate.
 *  - StrongBox is requested on API 28+ devices that support it (POC device
 *    RMX1851 falls back to TEE automatically when StrongBox is absent).
 *
 * SECURITY: this class never logs the passphrase, the keystream or key facts.
 */
class KeystorePassphraseProvider(context: Context) {

    private val appContext = context.applicationContext

    /** Opens (or creates) the AES-GCM Keystore key used to wrap the passphrase. */
    private fun obtainWrappingKey(): SecretKey {
        val alias = KEY_ALIAS
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // StrongBox is best-effort: most consumer hardware lacks the SE.
            // Build a separate spec so a failed StrongBox attempt does not
            // leave the fallback spec flagged as StrongBox-backed.
            try {
                val strongBoxSpec = baseSpecBuilder(alias)
                    .setIsStrongBoxBacked(true)
                    .build()
                generator.init(strongBoxSpec)
                return generator.generateKey()
            } catch (e: Exception) {
                Log.w(TAG, "StrongBox unavailable, falling back to TEE-backed key", e)
            }
        }
        generator.init(baseSpecBuilder(alias).build())
        return generator.generateKey()
    }

    private fun baseSpecBuilder(alias: String): KeyGenParameterSpec.Builder =
        KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)

    /**
     * Loads the existing passphrase or creates a fresh one on first use.
     * Returns exactly 32 bytes held in heap memory only for the duration of the
     * call chain that opens the database.
     */
    @Synchronized
    fun getOrCreatePassphrase(): ByteArray {
        val stored = readStoredBlob()
        if (stored != null) {
            return unwrap(stored)
        }
        val fresh = ByteArray(PASSPHRASE_SIZE).also { SecureRandom().nextBytes(it) }
        val wrapped = wrap(fresh)
        writeStoredBlob(wrapped)
        return fresh
    }

    /**
     * Replaces the stored passphrase with one recovered from a backup.
     *
     * A restored SQLCipher database is encrypted with the passphrase that was
     * active when the backup was taken. The backup bundle carries that raw
     * passphrase, so importing it here lets the restored files open on this
     * installation even though its Keystore key is new.
     */
    @Synchronized
    fun importPassphrase(plain: ByteArray) {
        require(plain.size == PASSPHRASE_SIZE) {
            "Backup passphrase must be $PASSPHRASE_SIZE bytes, was ${plain.size}"
        }
        writeStoredBlob(wrap(plain))
    }

    private fun wrap(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtainWrappingKey())
        val iv = cipher.iv
        require(iv.size == GCM_IV_SIZE) { "Unexpected Keystore GCM IV size: ${iv.size}" }
        val ciphertext = cipher.doFinal(plain)
        return packSealed(iv, ciphertext)
    }

    private fun unwrap(sealed: ByteArray): ByteArray {
        require(sealed.size > GCM_IV_SIZE) { "Corrupt sealed passphrase blob" }
        val iv = sealed.copyOfRange(0, GCM_IV_SIZE)
        val ciphertext = sealed.copyOfRange(GCM_IV_SIZE, sealed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, obtainWrappingKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun packSealed(iv: ByteArray, ciphertext: ByteArray): ByteArray =
        iv + ciphertext

    private fun readStoredBlob(): ByteArray? =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SEALED_PASSPHRASE, null)
            ?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }

    private fun writeStoredBlob(sealed: ByteArray) {
        // Commit synchronously: a restore imports the passphrase at startup
        // right before opening the swapped databases, and the caller may
        // restart the process soon after. An async apply() could be lost.
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(
                KEY_SEALED_PASSPHRASE,
                android.util.Base64.encodeToString(sealed, android.util.Base64.NO_WRAP)
            )
            .commit()
    }

    companion object {
        private const val TAG = "KeystorePassphrase"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nanuchat_sqlcipher_passphrase"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "nanuchat_keystore_prefs"
        private const val KEY_SEALED_PASSPHRASE = "sealed_sqlcipher_passphrase"
        private const val PASSPHRASE_SIZE = 32
        private const val GCM_IV_SIZE = 12
        private const val GCM_TAG_BITS = 128
    }
}
