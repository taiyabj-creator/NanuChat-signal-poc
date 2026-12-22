package com.nanu.chat.signalpoc.data

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted media, split across two channels:
 *
 *  - the **bytes** go to POST /attachments/upload, encrypted with a random
 *    AES-256-GCM key so the server only ever stores ciphertext;
 *  - the **key and metadata** ride inside the message body, which is already
 *    sealed with the Signal Protocol.
 *
 * Splitting it this way means the attachment is exactly as private as the
 * message that points at it: the server can drop the blob but never read it.
 */
object AttachmentEnvelope {

    /**
     * Control character prefix so a normal chat message can never be mistaken
     * for an attachment. JSON (and therefore the ciphertext) escapes it safely.
     */
    private const val PREFIX = "\u0001ncimg1:"

    /** How the composer renders an attachment in lists and quotes. */
    const val PLACEHOLDER = "Photo"

    /** Placeholder used instead of [PLACEHOLDER] for audio envelopes. */
    const val VOICE_PLACEHOLDER = "Voice message"

    /** Placeholder used for sticker envelopes. */
    const val STICKER_PLACEHOLDER = "Sticker"

    /** Placeholder used for GIF envelopes. */
    const val GIF_PLACEHOLDER = "GIF"

    /** Placeholder used for video envelopes. */
    const val VIDEO_PLACEHOLDER = "Video"

    /** Placeholder used for round video-note envelopes. */
    const val VIDEO_NOTE_PLACEHOLDER = "Video note"

    /**
     * Placeholder for a one-time photo. Its caption belongs to the picture and
     * must never surface in a list, quote, notification or text fallback once
     * the picture is gone.
     */
    const val VIEW_ONCE_PLACEHOLDER = "Photo"

    data class Meta(
        /** Base64 AES-256 key; travels only inside the encrypted body. */
        val key: String,
        val width: Int,
        val height: Int,
        val mime: String = "image/jpeg",
        val name: String = "photo.jpg",
        /** Plaintext size in bytes, for the info sheet. */
        val size: Long = 0L,
        /** Playback length for voice notes, in milliseconds. */
        val durationMs: Long = 0L,
        /** Rendered as a borderless sticker rather than a photo bubble. */
        val sticker: Boolean = false,
        /** Sent with WhatsApp's "HD" quality; the bubble shows an HD badge. */
        val hd: Boolean = false,
        /** Optional caption shown under the media, like WhatsApp's photo caption. */
        val caption: String = "",
        /** View-once (one-time view): media expires after first open. */
        val viewOnce: Boolean = false,
        /** Round WhatsApp "video note" recorded in the camera. */
        val videoNote: Boolean = false,
        /**
         * Tiny base64 JPEG preview of the media, embedded in the envelope so a
         * receiver can show a blurred thumbnail before the attachment itself is
         * downloaded. A few hundred bytes, and it rides inside the Signal
         * ciphertext like every other field.
         */
        val thumb: String? = null
    )

    fun isAudio(meta: Meta?): Boolean = meta?.mime?.startsWith("audio/") == true

    fun isSticker(meta: Meta?): Boolean = meta?.sticker == true

    fun isGif(meta: Meta?): Boolean = meta?.mime == "image/gif"

    fun isVideo(meta: Meta?): Boolean = meta?.mime?.startsWith("video/") == true

    fun isVideoNote(meta: Meta?): Boolean = isVideo(meta) && meta?.videoNote == true

    /** True for a non-image, non-audio, non-video, non-sticker attachment (a document). */
    fun isDocument(meta: Meta?): Boolean =
        meta != null && !isAudio(meta) && !isSticker(meta) && !isVideo(meta) &&
            !meta.mime.startsWith("image/")

    fun encode(meta: Meta): String = PREFIX + JSONObject()
        .put("v", 1)
        .put("key", meta.key)
        .put("w", meta.width)
        .put("h", meta.height)
        .put("mime", meta.mime)
        .put("name", meta.name)
        .put("size", meta.size)
        .put("dur", meta.durationMs)
        .put("sticker", meta.sticker)
        .put("hd", meta.hd)
        .put("cap", meta.caption)
        .put("vo", meta.viewOnce)
        .put("vnote", meta.videoNote)
        .put("thumb", meta.thumb ?: "")
        .toString()

    fun isAttachment(body: String): Boolean = body.startsWith(PREFIX)

    /**
     * Builds the tiny preview embedded in [Meta.thumb]. The long edge is capped
     * at [maxEdge] px and the JPEG quality is deliberately low: the receiver
     * blurs it anyway, so detail costs bytes for no benefit. Returns null for
     * images that cannot be decoded.
     */
    fun makeThumb(bytes: ByteArray, maxEdge: Int = 48, quality: Int = 40): String? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / maxEdge)
            val opts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sample
            }
            val decoded = android.graphics.BitmapFactory
                .decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val longEdge = maxOf(decoded.width, decoded.height)
            val scaled = if (longEdge > maxEdge) {
                val s = maxEdge.toFloat() / longEdge
                android.graphics.Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * s).toInt().coerceAtLeast(1),
                    (decoded.height * s).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    /** Returns null for a normal message, or when the envelope is malformed. */
    fun decode(body: String): Meta? {
        if (!isAttachment(body)) return null
        return try {
            val json = JSONObject(body.removePrefix(PREFIX))
            if (json.optInt("v", 0) != 1) return null
            val key = json.optString("key")
            if (key.isEmpty()) return null
            Meta(
                key = key,
                width = json.optInt("w", 0),
                height = json.optInt("h", 0),
                mime = json.optString("mime", "image/jpeg"),
                name = json.optString("name", "photo.jpg"),
                size = json.optLong("size", 0L),
                durationMs = json.optLong("dur", 0L),
                sticker = json.optBoolean("sticker", false),
                hd = json.optBoolean("hd", false),
                caption = json.optString("cap", ""),
                viewOnce = json.optBoolean("vo", false),
                videoNote = json.optBoolean("vnote", false),
                thumb = json.optString("thumb").takeIf { it.isNotBlank() }
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Text safe to show anywhere the raw body would leak (conversation list,
     * quote block, notification): the envelope itself is metadata, not copy.
     */
    fun preview(body: String): String {
        SpecialMessage.preview(body)?.let { return it }
        if (!isAttachment(body)) return body
        val meta = decode(body)
        return when {
            isAudio(meta) -> VOICE_PLACEHOLDER
            isSticker(meta) -> STICKER_PLACEHOLDER
            isGif(meta) -> GIF_PLACEHOLDER
            isVideoNote(meta) -> VIDEO_NOTE_PLACEHOLDER
            isVideo(meta) -> {
                val caption = meta?.caption?.trim().orEmpty()
                if (caption.isNotEmpty()) caption else VIDEO_PLACEHOLDER
            }
            isDocument(meta) -> meta?.name?.takeIf { it.isNotBlank() } ?: "Document"
            // A one-time photo never exposes its caption here: the caption is
            // drawn on the picture itself and dies with it.
            meta?.viewOnce == true -> VIEW_ONCE_PLACEHOLDER
            meta?.caption?.isNotBlank() == true -> meta.caption
            else -> PLACEHOLDER
        }
    }
}

/**
 * Location and contact shares.
 *
 * WhatsApp sends these as dedicated message types; this client keeps the
 * existing encrypted text pipeline and marks the body with a private prefix.
 * The marker is inside the Signal envelope, so the server still sees only
 * ciphertext, and older builds degrade to a readable [preview] line.
 */
object SpecialMessage {

    private const val LOCATION_PREFIX = "\u0001ncloc1:"
    private const val CONTACT_PREFIX = "\u0001nccontact1:"

    const val LOCATION_LABEL = "Location"
    const val CONTACT_LABEL = "Contact"

    data class Location(val latitude: Double, val longitude: Double)

    data class Contact(val name: String, val phone: String)

    sealed interface Body {
        data class SharedLocation(val location: Location) : Body
        data class SharedContact(val contact: Contact) : Body
    }

    fun location(latitude: Double, longitude: Double): String =
        LOCATION_PREFIX + JSONObject()
            .put("v", 1)
            .put("lat", latitude)
            .put("lng", longitude)
            .toString()

    fun contact(name: String, phone: String): String =
        CONTACT_PREFIX + JSONObject()
            .put("v", 1)
            .put("name", name)
            .put("phone", phone)
            .toString()

    fun decode(body: String): Body? = when {
        body.startsWith(LOCATION_PREFIX) -> runCatching {
            val json = JSONObject(body.removePrefix(LOCATION_PREFIX))
            if (json.optInt("v", 0) != 1) return null
            if (!json.has("lat") || !json.has("lng")) return null
            val lat = json.optDouble("lat", Double.NaN)
            val lng = json.optDouble("lng", Double.NaN)
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            Body.SharedLocation(Location(lat, lng))
        }.getOrNull()

        body.startsWith(CONTACT_PREFIX) -> runCatching {
            val json = JSONObject(body.removePrefix(CONTACT_PREFIX))
            if (json.optInt("v", 0) != 1) return null
            val name = json.optString("name").trim()
            val phone = json.optString("phone").trim()
            if (name.isEmpty() && phone.isEmpty()) return null
            Body.SharedContact(Contact(name, phone))
        }.getOrNull()

        else -> null
    }

    /** Human label used in quotes, list previews and notifications. */
    fun preview(body: String): String? = when {
        body.startsWith(LOCATION_PREFIX) -> LOCATION_LABEL
        body.startsWith(CONTACT_PREFIX) -> CONTACT_LABEL
        else -> null
    }
}

/** AES-256-GCM seal/open for attachment bodies. */
object AttachmentCrypto {

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 32
    private const val BUFFER_BYTES = 64 * 1024

    /**
     * Largest plaintext attachment the client will seal and upload. The server
     * cap (`upload_size_limit`: 5 GiB, nginx `client_max_body_size 5g`) applies
     * to the sealed payload, which adds 12-byte IV + 16-byte GCM tag, so leave
     * 64 bytes of headroom under 5 GiB.
     */
    const val MAX_FILE_BYTES = 5L * 1024 * 1024 * 1024 - 64L

    private val random = SecureRandom()

    data class SealedFile(val key: String, val plaintextSize: Long, val ciphertextSize: Long)

    /**
     * Streams [source] through AES-256-GCM into [payloadOut] as
     * `iv || ciphertext || tag`, never holding the whole file in memory. The
     * same wire format is read by [openFile] and the server is oblivious to it.
     */
    fun sealFile(
        source: File,
        payloadOut: File,
        maxBytes: Long = MAX_FILE_BYTES
    ): SealedFile {
        val key = ByteArray(KEY_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        var total = 0L
        payloadOut.outputStream().use { out ->
            out.write(iv)
            source.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    total += n
                    if (total > maxBytes) {
                        throw java.io.IOException("file size exceeds limit of $maxBytes bytes")
                    }
                    val chunk = cipher.update(buffer, 0, n)
                    if (chunk != null && chunk.isNotEmpty()) out.write(chunk)
                }
            }
            val tail = cipher.doFinal()
            if (tail.isNotEmpty()) out.write(tail)
        }
        return SealedFile(
            key = Base64.encodeToString(key, Base64.NO_WRAP),
            plaintextSize = total,
            ciphertextSize = payloadOut.length()
        )
    }

    /**
     * Streams a sealed payload back into [plaintextOut], verifying the GCM tag
     * on completion. Returns the plaintext size, or null when the payload is
     * truncated, tampered with or the key is invalid; partial output is removed.
     */
    fun openFile(payloadFile: File, plaintextOut: File, keyB64: String): Long? {
        if (payloadFile.length() <= IV_BYTES.toLong()) return null
        return try {
            val key = Base64.decode(keyB64, Base64.NO_WRAP)
            val header = ByteArray(IV_BYTES)
            var written = 0L
            payloadFile.inputStream().use { input ->
                var read = 0
                while (read < IV_BYTES) {
                    val n = input.read(header, read, IV_BYTES - read)
                    if (n < 0) {
                        plaintextOut.delete()
                        return null
                    }
                    read += n
                }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(key, "AES"),
                    GCMParameterSpec(TAG_BITS, header)
                )
                plaintextOut.outputStream().use { out ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        val chunk = cipher.update(buffer, 0, n)
                        if (chunk != null && chunk.isNotEmpty()) {
                            out.write(chunk)
                            written += chunk.size
                        }
                    }
                    val tail = cipher.doFinal()
                    if (tail.isNotEmpty()) {
                        out.write(tail)
                        written += tail.size
                    }
                }
            }
            written
        } catch (e: Exception) {
            plaintextOut.delete()
            null
        }
    }

    /** @return sealed bytes (`iv || ciphertext || tag`) and the Base64 key. */
    fun seal(plaintext: ByteArray): Pair<ByteArray, String> {
        val key = ByteArray(KEY_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        val sealed = cipher.doFinal(plaintext)

        val payload = ByteArray(iv.size + sealed.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(sealed, 0, payload, iv.size, sealed.size)

        return payload to Base64.encodeToString(key, Base64.NO_WRAP)
    }

    /** @return plaintext bytes, or null when the key/body pair is invalid. */
    fun open(payload: ByteArray, keyB64: String): ByteArray? {
        if (payload.size <= IV_BYTES) return null
        return try {
            val key = Base64.decode(keyB64, Base64.NO_WRAP)
            val iv = payload.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(payload, IV_BYTES, payload.size - IV_BYTES)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Decrypted attachment cache under `files/attachments`. Only ciphertext ever
 * leaves the device; what lands here has already been verified by GCM, so a
 * corrupted or tampered blob is never written.
 */
object AttachmentFiles {

    private const val DIR = "attachments"

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }

    private fun fileFor(context: Context, attachmentId: Long): File =
        File(dir(context), "$attachmentId.img")

    fun pathIfCached(context: Context, attachmentId: Long): String? =
        fileFor(context, attachmentId).takeIf { it.isFile && it.length() > 0L }?.absolutePath

    /**
     * Validates a path stored in the message row. Rows can outlive the cached
     * file (cache cleared, backup restored), and a stale path would otherwise
     * leave the bubble or viewer stuck on a spinner instead of downloading.
     */
    fun pathIfExists(path: String?): String? =
        path?.takeIf { runCatching { File(it).isFile }.getOrDefault(false) }

    fun write(context: Context, attachmentId: Long, bytes: ByteArray): String? = try {
        val target = fileFor(context, attachmentId)
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (temp.renameTo(target)) target.absolutePath else null
    } catch (e: Exception) {
        null
    }

    /** Scratch plaintext file next to the attachment cache; always delete if unused. */
    fun tempPlaintext(context: Context): File =
        File(dir(context), "tmp-${java.util.UUID.randomUUID()}.plain")

    /** Scratch ciphertext file for streaming upload/download; delete after use. */
    fun tempPayload(context: Context): File {
        context.cacheDir.mkdirs()
        return File(context.cacheDir, "payload-${java.util.UUID.randomUUID()}.enc")
    }

    /** Moves a finished plaintext file into the attachment cache after upload/download. */
    fun adopt(context: Context, attachmentId: Long, plaintext: File): String? = try {
        val target = fileFor(context, attachmentId)
        if (target.exists()) target.delete()
        if (plaintext.renameTo(target)) {
            target.absolutePath
        } else {
            // Fallback when cache/files dirs are on different mount points.
            plaintext.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            plaintext.delete()
            target.absolutePath
        }
    } catch (e: Exception) {
        plaintext.delete()
        null
    }
}
