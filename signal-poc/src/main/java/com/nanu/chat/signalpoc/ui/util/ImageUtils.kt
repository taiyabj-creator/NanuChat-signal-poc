package com.nanu.chat.signalpoc.ui.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Decodes a picked gallery image, downscales it and re-encodes it as JPEG.
 *
 * Phone photos are several megabytes and often far larger than the 512 KiB the
 * server accepts. The long edge is capped at [maxDimension] (1080 px, so the
 * full-screen viewer stays sharp on a 1080 px-wide phone rather than being
 * upscaled from a 512 px thumbnail). `ImageDecoder` (API 28+) also applies the
 * EXIF orientation, so camera photos are not uploaded sideways.
 */
fun loadAvatarBytes(
    context: Context,
    uri: Uri,
    maxDimension: Int = 1080
): ByteArray? {
    val bitmap = decodeScaled(context, uri, maxDimension) ?: return null
    return try {
        // Step quality down only if the first pass is still over the limit.
        for (quality in intArrayOf(92, 85, 75)) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val bytes = out.toByteArray()
            if (bytes.size <= MAX_AVATAR_BYTES) return bytes
        }
        // Last resort: a smaller image at moderate quality.
        val smaller = Bitmap.createScaledBitmap(
            bitmap,
            max(1, bitmap.width * 3 / 4),
            max(1, bitmap.height * 3 / 4),
            true
        )
        val out = ByteArrayOutputStream()
        smaller.compress(Bitmap.CompressFormat.JPEG, 70, out)
        if (smaller !== bitmap) smaller.recycle()
        out.toByteArray()
    } catch (e: Exception) {
        null
    } finally {
        bitmap.recycle()
    }
}

fun decodeScaled(context: Context, uri: Uri, maxDimension: Int): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // ImageDecoder defaults to a GPU-backed bitmap, and a hardware
            // bitmap cannot be drawn onto the software canvas the filter and
            // annotation exporter uses ("software rendering doesn't support
            // hardware bitmaps"). Decode into software memory so preview and
            // export share one pixel format.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val width = info.size.width
            val height = info.size.height
            val scale = min(1f, maxDimension.toFloat() / max(width, height).toFloat())
            if (scale < 1f) {
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1)
                )
            }
        }
    } else {
        // Decode bounds first so a huge image is never fully loaded.
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        var sample = 1
        while (max(options.outWidth, options.outHeight) / sample > maxDimension * 2) {
            sample *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        }?.let { decoded ->
            val scale = min(1f, maxDimension.toFloat() / max(decoded.width, decoded.height).toFloat())
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }
        }
    }
} catch (e: Exception) {
    android.util.Log.w("ImageUtils", "decodeScaled failed for $uri", e)
    null
}

/** Matches the server's per-avatar ceiling. */
const val MAX_AVATAR_BYTES = 512 * 1024

/**
 * Re-encodes a picked gallery/camera image for sending.
 *
 * Chat photos need to stay legible on a 1080 px-wide bubble, so the long edge
 * is capped at [maxDimension] (~1600 px) and JPEG quality is stepped down until
 * the payload is comfortably under a megabyte. A 12 MP phone photo lands around
 * 250-400 KiB, which uploads fast even on mobile data.
 */
fun loadChatImageBytes(
    context: Context,
    uri: Uri,
    maxDimension: Int = 1600,
    /** WhatsApp's HD uploads keep more detail, so they get a larger ceiling. */
    maxBytes: Int = MAX_CHAT_IMAGE_BYTES,
    /** First JPEG quality tried; HD starts higher than standard. */
    startQuality: Int = 85
): ByteArray? {
    val bitmap = decodeScaled(context, uri, maxDimension) ?: return null
    return try {
        val ladder = if (startQuality >= 90) intArrayOf(92, 85, 78) else intArrayOf(85, 75, 62)
        for (quality in ladder) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val bytes = out.toByteArray()
            if (bytes.size <= maxBytes) return bytes
        }
        val smaller = Bitmap.createScaledBitmap(
            bitmap,
            max(1, bitmap.width * 3 / 4),
            max(1, bitmap.height * 3 / 4),
            true
        )
        val out = ByteArrayOutputStream()
        smaller.compress(Bitmap.CompressFormat.JPEG, 70, out)
        if (smaller !== bitmap) smaller.recycle()
        out.toByteArray()
    } catch (e: Exception) {
        null
    } finally {
        bitmap.recycle()
    }
}

/** Pixel dimensions of an encoded image without decoding its pixels. */
fun imageDimensions(bytes: ByteArray): Pair<Int, Int> {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    return options.outWidth.coerceAtLeast(0) to options.outHeight.coerceAtLeast(0)
}

/**
 * One photo's non-destructive edit state, shared by the editor preview and the
 * exporter so what the user sees is what gets sent.
 *
 * [rotation] is degrees clockwise (0/90/180/270), [flipH] mirrors horizontally.
 * Crop is stored as normalized rect [0..1] of the oriented bitmap: left, top,
 * right, bottom. When all four are 0/1, the crop is the full frame.
 * [viewOnce] marks the media as view-once (disappears after first open).
 */
data class PhotoEdit(
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val caption: String = "",
    val viewOnce: Boolean = false,
    /** Freehand doodles, painted above the photo. */
    val strokes: List<PhotoStroke> = emptyList(),
    /** Text captions and emoji stickers placed on the photo. */
    val stickers: List<PhotoSticker> = emptyList(),
    /** Index into [PHOTO_FILTERS]; 0 is "no filter". */
    val filter: Int = 0
) {
    /** Whether a crop has been applied (different from full frame). */
    val hasCrop: Boolean
        get() = cropLeft > 0f || cropTop > 0f || cropRight < 1f || cropBottom < 1f

    /** Whether anything is drawn on top of the photo. */
    val hasOverlays: Boolean
        get() = strokes.isNotEmpty() || stickers.isNotEmpty()
}

/**
 * One freehand stroke, stored in normalized coordinates of the edited photo
 * (crop already applied) so the preview and the exported file agree.
 *
 * [points] is a flat `x0, y0, x1, y1, …` list in 0..1. [width] is a fraction of
 * the photo's short edge, which keeps brush weight independent of resolution.
 */
data class PhotoStroke(
    val points: List<Float>,
    val colorArgb: Int,
    val width: Float = 0.012f
)

/**
 * A text block or emoji placed on the photo. Both share the same interaction
 * (drag to move, pinch to resize/rotate), exactly like WhatsApp's annotations.
 */
data class PhotoSticker(
    val text: String,
    val emoji: Boolean = false,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    /** Index into [PHOTO_TEXT_FONTS]. */
    val font: Int = 0,
    /** WhatsApp's "background" style: solid pill behind the text. */
    val background: Boolean = false
)

/** Display names for the editor's font row, mirroring WhatsApp's set. */
val PHOTO_TEXT_FONTS = listOf("Sans", "Serif", "Mono", "Cursive")

/** Base text height as a fraction of the photo's short edge. */
const val TEXT_BASE_FRACTION = 0.095f

/** Base emoji height as a fraction of the photo's short edge. */
const val EMOJI_BASE_FRACTION = 0.15f

/**
 * WhatsApp's filter row (swipe up on a photo). Each entry is a 4×5 colour
 * matrix, the same representation both `android.graphics.ColorMatrix` and
 * Compose's `ColorMatrix` understand, so the preview and the export match.
 */
val PHOTO_FILTERS: List<FloatArray> = listOf(
    // 0 — Original
    floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    ),
    // 1 — Warm
    floatArrayOf(
        1.10f, 0f, 0f, 0f, 10f,
        0f, 1.02f, 0f, 0f, 2f,
        0f, 0f, 0.90f, 0f, -6f,
        0f, 0f, 0f, 1f, 0f
    ),
    // 2 — Cool
    floatArrayOf(
        0.92f, 0f, 0f, 0f, -4f,
        0f, 1.00f, 0f, 0f, 2f,
        0f, 0f, 1.10f, 0f, 10f,
        0f, 0f, 0f, 1f, 0f
    ),
    // 3 — Mono
    floatArrayOf(
        0.299f, 0.587f, 0.114f, 0f, 0f,
        0.299f, 0.587f, 0.114f, 0f, 0f,
        0.299f, 0.587f, 0.114f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    ),
    // 4 — Fade
    floatArrayOf(
        0.90f, 0f, 0f, 0f, 20f,
        0f, 0.90f, 0f, 0f, 20f,
        0f, 0f, 0.90f, 0f, 20f,
        0f, 0f, 0f, 1f, 0f
    ),
    // 5 — Vivid
    floatArrayOf(
        1.25f, -0.15f, -0.10f, 0f, 4f,
        -0.10f, 1.25f, -0.15f, 0f, 4f,
        -0.10f, -0.15f, 1.25f, 0f, 4f,
        0f, 0f, 0f, 1f, 0f
    )
)

/** Colour matrix for [PHOTO_FILTERS] index, clamped to the list. */
fun photoFilterMatrix(index: Int): FloatArray =
    PHOTO_FILTERS[index.coerceIn(0, PHOTO_FILTERS.lastIndex)]

/**
 * Ink colour for a [PhotoSticker].
 *
 * A sticker with WhatsApp's filled-background style is painted as dark text on
 * a coloured pill, so the ink flips to black; everything else uses the chosen
 * swatch directly.
 */
fun photoTextPaintColor(sticker: PhotoSticker): Int =
    if (sticker.background) android.graphics.Color.BLACK else sticker.colorArgb

/** Android typeface for a [PhotoSticker.font] index. */
fun photoTypeface(index: Int): android.graphics.Typeface = when (index % PHOTO_TEXT_FONTS.size) {
    1 -> android.graphics.Typeface.SERIF
    2 -> android.graphics.Typeface.MONOSPACE
    3 -> android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)
    else -> android.graphics.Typeface.SANS_SERIF
}

/**
 * Applies [edit] to the picked photo and re-encodes it for sending.
 *
 * Rotation/flip are baked in, the crop window is cut out of the oriented
 * bitmap, and the result is scaled to [maxDimension] and stepped down in JPEG
 * quality until it fits [maxBytes]. Mirrors [loadChatImageBytes] for the
 * unedited path.
 */
fun renderChatPhoto(
    context: Context,
    uri: Uri,
    edit: PhotoEdit,
    maxDimension: Int = 1600,
    maxBytes: Int = MAX_CHAT_IMAGE_BYTES,
    startQuality: Int = 85
): ByteArray? {
    val created = mutableListOf<Bitmap>()
    try {
        // Decode enough pixels that the crop window still holds full detail.
        // Decoding at the export size first and cropping afterwards is what made
        // crops look mushy: a quarter-frame crop came out as a 400 px sliver and
        // the viewer upscaled it.
        val source = decodeScaled(context, uri, cropDecodeEdge(maxDimension, edit))
            ?: return null
        created += source

        // 1. Orientation (rotation + horizontal flip).
        val oriented = if (edit.rotation % 360 != 0 || edit.flipH) {
            val matrix = android.graphics.Matrix().apply {
                if (edit.rotation % 360 != 0) postRotate((edit.rotation % 360).toFloat())
                if (edit.flipH) postScale(-1f, 1f)
            }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
                .also { created += it }
        } else {
            source
        }

        // 2. Crop window from the normalized rect, cut at source resolution.
        val (left, top, cropW, cropH) = cropWindow(
            oriented.width,
            oriented.height,
            edit
        )
        val cropped = if (left == 0 && top == 0 &&
            cropW == oriented.width && cropH == oriented.height
        ) {
            oriented
        } else {
            Bitmap.createBitmap(oriented, left, top, cropW, cropH).also { created += it }
        }

        // 3. Cap the long edge so a full-frame photo is not oversized.
        val longEdge = max(cropped.width, cropped.height)
        val scaled = if (longEdge <= maxDimension) {
            cropped
        } else {
            val scale = maxDimension.toFloat() / longEdge
            Bitmap.createScaledBitmap(
                cropped,
                (cropped.width * scale).toInt().coerceAtLeast(1),
                (cropped.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { created += it }
        }

        // 3b. Colour filter and annotations, painted at export resolution so
        // text and brush sizes match the editor preview pixel for pixel.
        val output = renderFilterAndOverlays(scaled, edit)
            .also { if (it !== scaled) created += it }

        // 4. JPEG quality ladder. If even the lowest quality is over the byte
        // ceiling, shrink and retry instead of uploading a file the server will
        // reject.
        val ladder = if (startQuality >= 90) intArrayOf(95, 90, 85, 78) else intArrayOf(90, 85, 78, 70)
        var attempt = 0
        var target = output
        while (true) {
            for (quality in ladder) {
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val bytes = out.toByteArray()
                if (bytes.size <= maxBytes) return bytes
            }
            if (attempt >= 2 || target.width <= 640) {
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.JPEG, ladder.last(), out)
                return out.toByteArray()
            }
            attempt++
            val shrunk = Bitmap.createScaledBitmap(
                target,
                max(1, target.width * 3 / 4),
                max(1, target.height * 3 / 4),
                true
            ).also { created += it }
            target = shrunk
        }
    } catch (e: Exception) {
        android.util.Log.w("ImageUtils", "renderChatPhoto failed", e)
        return null
    } finally {
        created.asReversed().forEach { runCatching { it.recycle() } }
    }
}

/**
 * Bakes the selected filter, freehand strokes, text and emoji into [bitmap].
 *
 * Everything is positioned in normalized coordinates, so a preview of any size
 * and the exported file draw identically. Returns [bitmap] itself when there is
 * nothing to add, letting the caller keep its recycle bookkeeping simple.
 */
fun renderFilterAndOverlays(bitmap: Bitmap, edit: PhotoEdit): Bitmap {
    if (edit.filter == 0 && !edit.hasOverlays) return bitmap

    // A filtered export starts from a blank canvas so the source pixels are
    // replaced exactly once; an overlay-only export just copies the photo.
    val output = if (edit.filter != 0) {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    } else {
        bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
    }
    // Defensive: the painter below is a software Canvas, which refuses a
    // hardware-backed bitmap. decodeScaled already asks for software memory,
    // but a caller passing a GPU bitmap must not lose the whole export.
    val softwareSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.config == Bitmap.Config.HARDWARE
    ) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
    } else {
        bitmap
    }
    val canvas = android.graphics.Canvas(output)
    val w = output.width.toFloat()
    val h = output.height.toFloat()
    val shortEdge = min(w, h)

    if (edit.filter != 0) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(
                android.graphics.ColorMatrix(photoFilterMatrix(edit.filter))
            )
        }
        canvas.drawBitmap(softwareSource, 0f, 0f, paint)
    }

    // Freehand strokes.
    edit.strokes.forEach { stroke ->
        if (stroke.points.size < 4) return@forEach
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke.colorArgb
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            strokeWidth = (stroke.width * shortEdge).coerceAtLeast(1f)
        }
        val path = android.graphics.Path()
        path.moveTo(stroke.points[0] * w, stroke.points[1] * h)
        var i = 2
        while (i + 1 < stroke.points.size) {
            path.lineTo(stroke.points[i] * w, stroke.points[i + 1] * h)
            i += 2
        }
        canvas.drawPath(path, paint)
    }

    // Text and emoji.
    edit.stickers.forEach { sticker ->
        if (sticker.text.isBlank()) return@forEach
        val baseSize = shortEdge * if (sticker.emoji) EMOJI_BASE_FRACTION else TEXT_BASE_FRACTION
        val textSize = (baseSize * sticker.scale).coerceAtLeast(1f)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = photoTextPaintColor(sticker)
            this.textSize = textSize
            typeface = photoTypeface(sticker.font)
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val cx = sticker.x * w
        val cy = sticker.y * h
        val baseline = cy - (paint.ascent() + paint.descent()) / 2f
        canvas.save()
        canvas.rotate(sticker.rotation, cx, cy)
        if (sticker.background) {
            val pad = textSize * 0.28f
            val textWidth = paint.measureText(sticker.text)
            val top = cy - textSize * 0.72f
            val bottom = cy + textSize * 0.72f
            canvas.drawRoundRect(
                cx - textWidth / 2f - pad,
                top,
                cx + textWidth / 2f + pad,
                bottom,
                pad,
                pad,
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = sticker.colorArgb
                }
            )
        }
        canvas.drawText(sticker.text, cx, baseline, paint)
        canvas.restore()
    }
    return output
}

/**
 * Long edge of the source decode needed so [edit]'s crop window still holds
 * [maxDimension] pixels. A crop that keeps a quarter of the frame must be
 * decoded at roughly 4x the export size; otherwise the saved photo is an
 * upscaled sliver. The ceiling keeps the transient decode inside a sane heap
 * budget on low-memory devices.
 */
internal fun cropDecodeEdge(maxDimension: Int, edit: PhotoEdit): Int {
    // The crop's share of the long edge is always at least the smaller of the
    // two fractions (whichever side of the photo is long), so this bound never
    // under-decodes; a lopsided crop only costs a little extra memory, capped
    // below.
    val kept = min(
        edit.cropRight - edit.cropLeft,
        edit.cropBottom - edit.cropTop
    ).coerceIn(0f, 1f)
    if (kept >= 0.999f) return maxDimension
    val heapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024)
    val ceiling = max(maxDimension, if (heapMb >= 256) 3840 else 2560)
    val needed = (maxDimension / kept).toInt().coerceAtLeast(maxDimension)
    return needed.coerceAtMost(ceiling)
}

/** Crop rect as `[left, top, width, height]` for the given edit state. */
internal fun cropWindow(
    width: Int,
    height: Int,
    edit: PhotoEdit
): IntArray {
    val cropW = (width * (edit.cropRight - edit.cropLeft)).toInt().coerceIn(1, width)
    val cropH = (height * (edit.cropBottom - edit.cropTop)).toInt().coerceIn(1, height)
    val left = (width * edit.cropLeft).toInt().coerceIn(0, width - cropW)
    val top = (height * edit.cropTop).toInt().coerceIn(0, height - cropH)
    return intArrayOf(left, top, cropW, cropH)
}


/**
 * Copies a photo into the shared `NanuChat Images` folder (and the gallery),
 * the way messengers do, so it survives the app's own cache and is visible to
 * other apps.
 */
fun saveImageToGallery(
    context: Context,
    bytes: ByteArray,
    displayName: String? = null
): android.net.Uri? = com.nanu.chat.signalpoc.data.ReceivedMedia
    .saveImage(context, bytes, displayName)
    ?.let { android.net.Uri.fromFile(it) }

/** Owner-drawn ceiling for a compressed chat photo. */
const val MAX_CHAT_IMAGE_BYTES = 900 * 1024

/** Best-effort display name for a picked document/image URI. */
fun displayName(context: Context, uri: Uri, fallback: String = "photo.jpg"): String {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                cursor.getString(index)?.takeIf { it.isNotBlank() } ?: fallback
            } else {
                fallback
            }
        } ?: fallback
    } catch (e: Exception) {
        fallback
    }
}
