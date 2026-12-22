package com.nanu.chat.signalpoc.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** One sticker available to the composer. [file] is an app-private copy. */
data class Sticker(
    val id: String,
    val file: File,
    /** WhatsApp pack id from the sticker's WebP metadata, when present. */
    val packId: String? = null,
    /** Human-readable pack name from the sticker's WebP metadata. */
    val packName: String? = null
) {
    val path: String get() = file.absolutePath
}

/** A group of stickers that share WhatsApp pack metadata. */
data class StickerPack(
    val id: String,
    val name: String,
    val stickers: List<Sticker>
) {
    /** First sticker doubles as the pack's tray icon, like WhatsApp. */
    val cover: Sticker? get() = stickers.firstOrNull()
}

/** Groups a flat library into WhatsApp-style packs, newest metadata wins. */
fun buildStickerPacks(stickers: List<Sticker>): List<StickerPack> {
    if (stickers.isEmpty()) return emptyList()
    return stickers
        .groupBy { it.packId?.takeIf { id -> id.isNotBlank() } ?: it.packName ?: "" }
        .map { (id, list) ->
            StickerPack(
                id = id.ifBlank { "library" },
                name = list.firstOrNull()?.packName?.takeIf { it.isNotBlank() } ?: "My stickers",
                stickers = list.sortedBy { it.id.lowercase() }
            )
        }
        .sortedBy { it.name.lowercase() }
}

/**
 * Local sticker library.
 *
 * Stickers are copied out of WhatsApp's on-device sticker folder into
 * app-private storage on first import. Copying rather than reading in place
 * means the library keeps working after the storage permission is revoked and
 * keeps working on releases where scoped storage hides `Android/media`.
 *
 * WhatsApp writes each sticker as a standalone animated `.webp` (256x256) in
 * `WhatsApp/Media/WhatsApp Stickers`, so a pack is just a folder of files.
 */
class StickerStore(context: Context) {

    private val appContext = context.applicationContext

    /**
     * The library now lives in the public NanuChat media tree (with a
     * `.nomedia` marker), matching WhatsApp's own sticker folder. The old
     * app-private directory is migrated in the background on first launch.
     */
    private val dir = MediaFolders.stickers(appContext)
    private val legacyDir = File(appContext.filesDir, "stickers")

    /** Cache of pack metadata keyed by file name, persisted between launches. */
    private val metaPrefs =
        appContext.getSharedPreferences("nanuchat_stickers", Context.MODE_PRIVATE)
    private val packMeta: MutableMap<String, PackMeta> = loadPackMeta()

    private val _stickers = MutableStateFlow(read())
    val stickers: StateFlow<List<Sticker>> = _stickers.asStateFlow()

    init {
        val needsMigration = legacyDir.isDirectory
        if (needsMigration) {
            Thread({
                migrateLegacy()
                _stickers.value = read()
                enrichPacks()
            }, "sticker-migrate").apply { isDaemon = true }.start()
        } else {
            // Pack names live inside each animated WebP's XMP chunk. Reading
            // 500 of them at startup would stall the first frame, so the cached
            // map is used first and the library is enriched in the background.
            Thread({ enrichPacks() }, "sticker-packs").apply { isDaemon = true }.start()
        }
    }

    private fun read(): List<Sticker> {
        val fromPublic = dir.listFiles { file ->
            file.isFile && file.extension.equals("webp", true)
        }.orEmpty().toList()
        val fromLegacy = legacyDir.listFiles { file ->
            file.isFile && file.extension.equals("webp", true)
        }.orEmpty().toList()
        return (fromPublic + fromLegacy)
            .distinctBy { it.name }
            // Newest first, so a sticker just added to the library lands at the
            // top of "All stickers" the way WhatsApp orders "My stickers".
            .sortedWith(
                compareByDescending<File> { it.lastModified() }
                    .thenBy { it.name.lowercase() }
            )
            .map {
                val meta = packMeta[it.name]
                Sticker(
                    id = it.nameWithoutExtension,
                    file = it,
                    packId = meta?.id,
                    packName = meta?.name
                )
            }
    }

    private data class PackMeta(val id: String?, val name: String?)

    private fun loadPackMeta(): MutableMap<String, PackMeta> {
        val raw = metaPrefs.getString(KEY_PACK_META, null) ?: return mutableMapOf()
        return runCatching {
            val json = org.json.JSONObject(raw)
            mutableMapOf<String, PackMeta>().apply {
                json.keys().forEach { name ->
                    val entry = json.optJSONObject(name) ?: return@forEach
                    put(
                        name,
                        PackMeta(
                            id = entry.optString("id").takeIf { it.isNotBlank() },
                            name = entry.optString("name").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(mutableMapOf())
    }

    private fun savePackMeta() {
        runCatching {
            val json = org.json.JSONObject()
            packMeta.forEach { (name, meta) ->
                json.put(
                    name,
                    org.json.JSONObject().apply {
                        meta.id?.let { put("id", it) }
                        meta.name?.let { put("name", it) }
                    }
                )
            }
            metaPrefs.edit().putString(KEY_PACK_META, json.toString()).apply()
        }
    }

    /**
     * Reads the WhatsApp XMP block out of every sticker and records its pack.
     * Animated sticker WebP files carry `sticker-pack-id` / `sticker-pack-name`
     * in the XMP chunk, which is what WhatsApp uses to build its pack board.
     */
    private fun enrichPacks() {
        val files = (dir.listFiles().orEmpty().toList() + legacyDir.listFiles().orEmpty().toList())
            .filter { it.isFile && it.extension.equals("webp", true) }
        var changed = false
        files.forEach { file ->
            if (packMeta.containsKey(file.name)) return@forEach
            val meta = readPackMeta(file) ?: return@forEach
            packMeta[file.name] = meta
            changed = true
        }
        if (changed) {
            savePackMeta()
            _stickers.value = read()
        }
    }

    private fun readPackMeta(file: File): PackMeta? = runCatching {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            if (raf.read(header) != 12) return@use null
            if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WEBP") return@use null

            var position = 12L
            val total = raf.length()
            while (position + 8 <= total) {
                raf.seek(position)
                val chunk = ByteArray(8)
                if (raf.read(chunk) != 8) break
                val id = String(chunk, 0, 4)
                val size = (chunk[4].toInt() and 0xFF) or
                    ((chunk[5].toInt() and 0xFF) shl 8) or
                    ((chunk[6].toInt() and 0xFF) shl 16) or
                    ((chunk[7].toInt() and 0xFF) shl 24)
                if (size < 0 || size > total) break

                if (id == "XMP " || id == "EXIF") {
                    val bytes = ByteArray(size.coerceAtMost(64 * 1024))
                    raf.readFully(bytes)
                    val text = String(bytes, Charsets.UTF_8)
                    val packId = PACK_ID.find(text)?.groupValues?.get(1)
                    val packName = PACK_NAME.find(text)?.groupValues?.get(1)
                        ?: PACK_NAME_ALT.find(text)?.groupValues?.get(1)
                    if (packId != null || packName != null) {
                        return@use PackMeta(packId, packName?.let(::decodeXml))
                    }
                }
                // RIFF chunks pad to an even byte count.
                position += 8L + size + (size and 1)
            }
            null
        }
    }.getOrNull()

    private fun decodeXml(value: String): String =
        value.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

    private fun migrateLegacy() {
        val sources = legacyDir.listFiles { file ->
            file.isFile && file.extension.equals("webp", true)
        } ?: return
        if (!dir.exists() && !dir.mkdirs()) return
        sources.forEach { source ->
            val target = File(dir, source.name)
            val done = runCatching {
                if (!target.exists() || target.length() != source.length()) {
                    source.copyTo(target, overwrite = true)
                }
                true
            }.getOrDefault(false)
            if (done) runCatching { source.delete() }
        }
    }

    /** Re-reads the directory after an import. */
    fun refresh() {
        _stickers.value = read()
        // Read pack metadata for any sticker that just arrived so it lands in
        // its WhatsApp pack immediately instead of the catch-all tray.
        Thread({ enrichPacks() }, "sticker-packs").apply { isDaemon = true }.start()
    }

    /**
     * Directories WhatsApp uses for saved stickers, newest layout first. Only
     * the first that exists with content is used, so a device with both an old
     * and a new WhatsApp install does not import duplicates.
     */
    private fun whatsAppStickerDirs(): List<File> {
        val external = Environment.getExternalStorageDirectory()
        return buildList {
            add(File(external, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers"))
            add(File(external, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Stickers"))
            add(File(external, "WhatsApp/Media/WhatsApp Stickers"))
            add(File(external, "WhatsApp Business/Media/WhatsApp Stickers"))
        }
    }

    /**
     * Copies every WhatsApp sticker that is not in the library yet.
     *
     * @return how many stickers are in the library afterwards.
     */
    suspend fun importFromWhatsApp(): Int = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) return@withContext _stickers.value.size

        var copied = 0
        whatsAppStickerDirs().forEach { source ->
            val files = source.listFiles { file ->
                file.isFile && file.extension.equals("webp", true) && file.length() > 0
            } ?: return@forEach

            files.forEach { sourceFile ->
                val target = File(dir, uniqueName(sourceFile.name))
                if (target.exists() && target.length() == sourceFile.length()) return@forEach

                runCatching {
                    sourceFile.inputStream().use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    copied++
                }.onFailure { error ->
                    Log.w(TAG, "could not import ${sourceFile.name}", error)
                    target.delete()
                }
            }
        }

        // Android 11+ scoped storage can hide another app's Android/media folder
        // from File.listFiles even when the media permission is granted. MediaStore
        // indexes those files, so it is the reliable path on modern releases.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            copied += importFromMediaStore(dir)
        }

        if (copied > 0) {
            Log.i(TAG, "imported $copied WhatsApp stickers")
            _stickers.value = read()
        }
        _stickers.value.size
    }

    /**
     * Copies every indexed file whose relative path is a WhatsApp sticker folder.
     * Works with READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE without "all files"
     * access, including WhatsApp Business.
     */
    private fun importFromMediaStore(target: File): Int {
        var copied = 0
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%WhatsApp Stickers%")

        runCatching {
            appContext.contentResolver.query(collection, projection, selection, args, null)
                ?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    while (cursor.moveToNext() && copied < 4000) {
                        val name = cursor.getString(nameColumn) ?: continue
                        if (!name.endsWith(".webp", ignoreCase = true)) continue

                        val destination = File(target, uniqueName(name))
                        if (destination.exists() && destination.length() > 0) continue

                        val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                        runCatching {
                            appContext.contentResolver.openInputStream(uri)?.use { input ->
                                destination.outputStream().use { output -> input.copyTo(output) }
                            } ?: return@runCatching
                            copied++
                        }.onFailure { error ->
                            Log.w(TAG, "could not import $uri", error)
                            destination.delete()
                        }
                    }
                }
        }.onFailure { error ->
            Log.w(TAG, "MediaStore sticker query failed", error)
        }
        return copied
    }

    /**
     * Imports stickers picked through the system file picker. Works on every
     * Android release without any storage permission, so it is the fallback
     * when direct access to WhatsApp's folder is not possible.
     */
    suspend fun importUris(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) return@withContext _stickers.value.size

        var copied = 0
        uris.forEach { uri ->
            val name = queryDisplayName(uri) ?: "sticker-${System.currentTimeMillis()}.webp"
            val target = File(dir, uniqueName(name))
            runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                } ?: return@forEach
                copied++
            }.onFailure { error ->
                Log.w(TAG, "could not import $uri", error)
                target.delete()
            }
        }

        if (copied > 0) _stickers.value = read()
        _stickers.value.size
    }

    /**
     * Saves a sticker received in a chat into the local library, the way
     * WhatsApp's "Add to my stickers" does.
     *
     * The bytes are re-encoded to WebP when possible so the entry matches the
     * rest of the library (the picker only reads `.webp`). When re-encoding is
     * not possible the original file is copied as-is.
     *
     * @return the stored sticker, or null when the source cannot be read.
     */
    suspend fun saveStickerFile(source: File): Sticker? = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) return@withContext null
        if (!source.isFile || source.length() == 0L) return@withContext null

        // Reuse the existing entry when the same sticker is saved twice.
        val existing = read().firstOrNull { it.file.length() == source.length() && sameBytes(it.file, source) }
        if (existing != null) return@withContext existing

        val baseName = source.nameWithoutExtension.ifBlank { "sticker" }
        val target = File(dir, uniqueName("saved-$baseName-${System.currentTimeMillis()}.webp"))

        val saved = runCatching {
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            target
        }.getOrNull()

        if (saved == null || saved.length() == 0L) {
            saved?.delete()
            Log.w(TAG, "could not save sticker ${source.name}")
            return@withContext null
        }

        _stickers.value = read()
        Sticker(id = saved.nameWithoutExtension, file = saved)
    }

    /** True when an identical sticker is already in the local library. */
    suspend fun contains(source: File): Boolean = withContext(Dispatchers.IO) {
        if (!source.isFile || source.length() == 0L) return@withContext false
        read().any { it.file.length() == source.length() && sameBytes(it.file, source) }
    }

    /** The library entry matching [source] byte-for-byte, if any. */
    suspend fun find(source: File): Sticker? = withContext(Dispatchers.IO) {
        if (!source.isFile || source.length() == 0L) return@withContext null
        read().firstOrNull { it.file.length() == source.length() && sameBytes(it.file, source) }
    }

    /**
     * Deletes a sticker from the local library, the way WhatsApp's "Remove
     * sticker" does. The pack metadata entry is dropped too so a re-import
     * starts clean.
     */
    fun remove(sticker: Sticker): Boolean {
        val deleted = runCatching { sticker.file.delete() }.getOrDefault(false)
        if (deleted) {
            packMeta.remove(sticker.file.name)
            savePackMeta()
            _stickers.value = read()
        }
        return deleted
    }

    /** Removes a sticker by library id (file name without extension). */
    fun removeById(id: String): Boolean {
        val sticker = _stickers.value.firstOrNull { it.id == id } ?: return false
        return remove(sticker)
    }

    private fun sameBytes(first: File, second: File): Boolean = runCatching {
        first.readBytes().contentEquals(second.readBytes())
    }.getOrDefault(false)

    private fun uniqueName(rawName: String): String {
        val safe = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "sticker.webp" }
        return if (safe.lowercase().endsWith(".webp")) safe else "$safe.webp"
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0) cursor.getString(index) else null
        }
    }.getOrNull()

    private companion object {
        const val TAG = "StickerStore"
        const val KEY_PACK_META = "pack_meta"

        // WhatsApp writes the pack identity as flat XMP attributes:
        //   {"sticker-pack-id":"…","sticker-pack-name":"…"}
        val PACK_ID = Regex("\"sticker-pack-id\"\\s*:\\s*\"([^\"]+)\"")
        val PACK_NAME = Regex("\"sticker-pack-name\"\\s*:\\s*\"([^\"]+)\"")
        val PACK_NAME_ALT = Regex("<sticker-pack-name>([^<]+)</sticker-pack-name>")
    }
}

/**
 * The user's own sticker set — WhatsApp's "My stickers".
 *
 * WhatsApp lets you add any sticker to your own set from a chat, and that set
 * sits in front of the packs in the sticker rail. Only the sticker id (file
 * name) is stored, newest first, so a sticker just added is the first tile.
 * Deleting the underlying sticker from the library leaves a dangling id that is
 * simply skipped when the set is resolved against the library.
 */
object StickerFavorites {
    private const val PREFS = "nanuchat_stickers"
    private const val KEY = "favorites"
    private const val MAX = 500

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun contains(context: Context, id: String): Boolean =
        id.isNotBlank() && load(context).contains(id)

    /** Adds [id] at the top of the set and returns the updated list. */
    fun add(context: Context, id: String): List<String> {
        if (id.isBlank()) return load(context)
        val updated = (listOf(id) + load(context).filter { it != id }).take(MAX)
        save(context, updated)
        return updated
    }

    /** Removes [id] from the set and returns the updated list. */
    fun remove(context: Context, id: String): List<String> {
        val updated = load(context).filter { it != id }
        save(context, updated)
        return updated
    }

    private fun save(context: Context, ids: List<String>) {
        runCatching {
            val array = org.json.JSONArray()
            ids.forEach { array.put(it) }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, array.toString())
                .apply()
        }
    }
}
