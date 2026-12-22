package com.nanu.chat.signalpoc.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * WhatsApp-style on-device media tree.
 *
 * Every received attachment is copied out of the encrypted cache into a
 * user-visible folder named after its type, so it survives cache eviction and
 * can be found with a file manager:
 *
 *   Android/media/<package>/NanuChat/Media/
 *     NanuChat Images/
 *     NanuChat GIFs/
 *     NanuChat Stickers/
 *     NanuChat Voice Notes/
 *     NanuChat Audio/
 *     NanuChat Video/
 *     NanuChat Documents/
 *
 * Images are scanned into MediaStore so they appear in the gallery. Stickers
 * and GIFs get a `.nomedia` marker (WhatsApp does the same) so gallery apps
 * ignore them; they still live in the public folder and can be browsed with a
 * file manager.
 *
 * `getExternalMediaDirs()` is the app-specific media directory introduced for
 * scoped storage. It needs no runtime permission and is scanned by MediaStore,
 * which makes it the closest equivalent of WhatsApp's own
 * `Android/media/com.whatsapp/WhatsApp/Media` tree.
 */
object MediaFolders {

    const val IMAGES = "NanuChat Images"
    const val GIFS = "NanuChat GIFs"
    const val STICKERS = "NanuChat Stickers"
    const val VOICE_NOTES = "NanuChat Voice Notes"
    const val AUDIO = "NanuChat Audio"
    const val VIDEO = "NanuChat Video"
    const val DOCUMENTS = "NanuChat Documents"

    /** Root of the NanuChat media tree, created on first use. */
    fun root(context: Context): File {
        val base = context.getExternalMediaDirs().firstOrNull() ?: context.filesDir
        return File(base, "NanuChat/Media").apply { if (!exists()) mkdirs() }
    }

    /**
     * Returns (and creates) one media subfolder. Non-gallery folders get a
     * `.nomedia` marker so the gallery does not list stickers, GIFs or other
     * non-photo formats. Images and videos are indexed by the gallery instead,
     * matching WhatsApp's media tree.
     */
    fun folder(context: Context, name: String): File {
        val dir = File(root(context), name)
        if (!dir.exists()) dir.mkdirs()
        val marker = File(dir, ".nomedia")
        if (name != IMAGES && name != VIDEO) {
            if (!marker.exists()) runCatching { marker.createNewFile() }
        } else if (marker.exists()) {
            // Drop a stale marker left by older builds so gallery apps list it.
            runCatching { marker.delete() }
        }
        return dir
    }

    fun images(context: Context): File = folder(context, IMAGES)
    fun gifs(context: Context): File = folder(context, GIFS)
    fun stickers(context: Context): File = folder(context, STICKERS)
    fun voiceNotes(context: Context): File = folder(context, VOICE_NOTES)
    fun audio(context: Context): File = folder(context, AUDIO)
    fun video(context: Context): File = folder(context, VIDEO)
    fun documents(context: Context): File = folder(context, DOCUMENTS)
}

/**
 * Persists received media into the matching [MediaFolders] subfolder.
 *
 * The file name embeds the attachment id, so downloading the same attachment
 * twice cannot create duplicates. Images are scanned into MediaStore after
 * writing; stickers and GIFs are not, because their folder carries `.nomedia`.
 */
object ReceivedMedia {

    private const val TAG = "ReceivedMedia"

    private enum class Kind(val prefix: String, val folder: (Context) -> File) {
        IMAGE("IMG", MediaFolders::images),
        GIF("GIF", MediaFolders::gifs),
        STICKER("STK", MediaFolders::stickers),
        VOICE("PTT", MediaFolders::voiceNotes),
        AUDIO("AUD", MediaFolders::audio),
        VIDEO("VID", MediaFolders::video),
        DOCUMENT("DOC", MediaFolders::documents)
    }

    /** Copies a received attachment into its type folder. Safe to call twice. */
    fun save(
        context: Context,
        attachmentId: Long,
        bytes: ByteArray,
        meta: AttachmentEnvelope.Meta
    ): File? {
        if (bytes.isEmpty()) return null
        val kind = kindFor(meta)
        val target = File(kind.folder(context), fileName(attachmentId, meta, kind))
        if (target.isFile && target.length() == bytes.size.toLong()) return target

        return try {
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return null
            }
            if (kind == Kind.IMAGE || kind == Kind.VIDEO) scan(context, target, meta.mime)
            target
        } catch (e: Exception) {
            Log.w(TAG, "could not save received ${meta.mime}", e)
            null
        }
    }

    /**
     * Streaming variant of [save]: copies from a decrypted file so large
     * received media never has to fit in memory.
     */
    fun saveFromFile(
        context: Context,
        attachmentId: Long,
        source: File,
        meta: AttachmentEnvelope.Meta
    ): File? {
        if (!source.isFile || source.length() == 0L) return null
        val kind = kindFor(meta)
        val target = File(kind.folder(context), fileName(attachmentId, meta, kind))
        if (target.isFile && target.length() == source.length()) return target

        return try {
            val temp = File(target.parentFile, "${target.name}.tmp")
            source.inputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return null
            }
            if (kind == Kind.IMAGE || kind == Kind.VIDEO) scan(context, target, meta.mime)
            target
        } catch (e: Exception) {
            Log.w(TAG, "could not save received ${meta.mime}", e)
            null
        }
    }

    /** True when the attachment already exists in its type folder. */
    fun isSaved(
        context: Context,
        attachmentId: Long,
        meta: AttachmentEnvelope.Meta
    ): Boolean {
        val kind = kindFor(meta)
        return File(kind.folder(context), fileName(attachmentId, meta, kind)).isFile
    }

    /**
     * One-time cleanup for builds that saved every attachment as a `.jpg` in
     * `Pictures/NanuChat` (including stickers, GIFs and voice notes). Real
     * photos are moved into `NanuChat Images`; non-photo entries are deleted so
     * the gallery stops listing them.
     */
    fun migrateLegacyGallery(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val prefs = context.getSharedPreferences("nanuchat_media", Context.MODE_PRIVATE)
        if (prefs.getBoolean("legacy_gallery_migrated", false)) return

        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.MediaColumns.OWNER_PACKAGE_NAME
        )
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} = ?"
        val args = arrayOf("Pictures/NanuChat/")

        runCatching {
            resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val ownerColumn = cursor.getColumnIndex(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
                while (cursor.moveToNext()) {
                    val owner = if (ownerColumn >= 0) cursor.getString(ownerColumn) else null
                    // Another NanuChat flavour (e.g. the test clone) may share
                    // Pictures/NanuChat; only migrate rows this app owns.
                    if (!owner.isNullOrEmpty() && owner != context.packageName) continue

                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                    val name = cursor.getString(nameColumn).orEmpty()
                    val legacyNonPhoto = name.contains("sticker", true) ||
                        name.contains("animation", true) ||
                        name.contains("voice", true) ||
                        name.contains(".webp", true) ||
                        name.contains(".gif", true) ||
                        name.contains(".m4a", true)

                    val handled = if (legacyNonPhoto) {
                        true
                    } else {
                        val bytes = runCatching {
                            resolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull()
                        if (bytes != null) {
                            val base = name.substringBeforeLast('.').ifBlank { "IMG" }
                            saveImage(context, bytes, "$base.jpg") != null
                        } else {
                            false
                        }
                    }
                    if (handled) runCatching { resolver.delete(uri, null, null) }
                }
            }
        }.onFailure { Log.w(TAG, "legacy gallery migration failed", it) }

        prefs.edit().putBoolean("legacy_gallery_migrated", true).apply()
    }

    /**
     * Manual "Save" from the media viewer. Uses the same Images folder as the
     * automatic receive path, so there is one gallery location for photos.
     */
    fun saveImage(
        context: Context,
        bytes: ByteArray,
        preferredName: String? = null
    ): File? {
        if (bytes.isEmpty()) return null
        val dir = MediaFolders.images(context)
        val rawName = preferredName?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "IMG-${stamp()}.jpg"
        val base = sanitize(rawName.substringBeforeLast('.', rawName))
        val ext = sanitize(rawName.substringAfterLast('.', "jpg")).ifBlank { "jpg" }
        var target = File(dir, "$base-${stamp()}.$ext")
        var attempt = 1
        while (target.exists()) {
            target = File(dir, "$base-${stamp()}-${attempt++}.$ext")
        }
        return try {
            target.writeBytes(bytes)
            scan(context, target, mimeForExtension(ext))
            target
        } catch (e: Exception) {
            Log.w(TAG, "could not save image", e)
            null
        }
    }

    private fun kindFor(meta: AttachmentEnvelope.Meta): Kind = when {
        AttachmentEnvelope.isSticker(meta) -> Kind.STICKER
        AttachmentEnvelope.isGif(meta) -> Kind.GIF
        AttachmentEnvelope.isAudio(meta) -> Kind.VOICE
        meta.mime.startsWith("video/") -> Kind.VIDEO
        meta.mime.startsWith("image/") -> Kind.IMAGE
        else -> Kind.DOCUMENT
    }

    private fun fileName(
        attachmentId: Long,
        meta: AttachmentEnvelope.Meta,
        kind: Kind
    ): String = "${kind.prefix}-$attachmentId.${extensionFor(meta)}"

    private fun extensionFor(meta: AttachmentEnvelope.Meta): String {
        val fromName = meta.name.substringAfterLast('.', "").lowercase(Locale.US)
        if (fromName.isNotEmpty() && fromName.length <= 5 && fromName.all { it.isLetterOrDigit() }) {
            return fromName
        }
        return when {
            meta.mime == "image/jpeg" -> "jpg"
            meta.mime == "image/png" -> "png"
            meta.mime == "image/webp" -> "webp"
            meta.mime == "image/gif" -> "gif"
            meta.mime == "audio/mp4" -> "m4a"
            meta.mime.startsWith("audio/") -> "m4a"
            meta.mime.startsWith("video/") -> "mp4"
            else -> "bin"
        }
    }

    private fun mimeForExtension(extension: String): String = when (extension.lowercase(Locale.US)) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic", "heif" -> "image/heic"
        else -> "image/jpeg"
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    /**
     * Removes view-once photos an older build copied into the public gallery
     * folder, both from disk and from `MediaStore`.
     */
    fun purgeViewOnce(context: Context, attachmentIds: Collection<Long>) {
        if (attachmentIds.isEmpty()) return
        val dir = MediaFolders.images(context)
        val resolver = context.contentResolver
        attachmentIds.forEach { id ->
            dir.listFiles()?.forEach { file ->
                if (!file.name.startsWith("IMG-$id.")) return@forEach
                // Delete the MediaStore row first so the gallery drops it even
                // when the file itself is already gone.
                runCatching {
                    resolver.delete(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                        arrayOf(file.name)
                    )
                }
                runCatching { file.delete() }
            }
        }
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "IMG" }

    private fun scan(context: Context, file: File, mime: String) {
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(mime.ifBlank { "image/jpeg" }),
                null
            )
        }
    }
}
