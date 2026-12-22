package com.nanu.chat.signalpoc.ui.screen

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.util.EMOJI_BASE_FRACTION
import com.nanu.chat.signalpoc.ui.util.PHOTO_FILTERS
import com.nanu.chat.signalpoc.ui.util.PHOTO_TEXT_FONTS
import com.nanu.chat.signalpoc.ui.util.PhotoEdit
import com.nanu.chat.signalpoc.ui.util.PhotoSticker
import com.nanu.chat.signalpoc.ui.util.PhotoStroke
import com.nanu.chat.signalpoc.ui.util.TEXT_BASE_FRACTION
import com.nanu.chat.signalpoc.ui.util.decodeScaled
import com.nanu.chat.signalpoc.ui.util.photoFilterMatrix
import com.nanu.chat.signalpoc.ui.util.photoTextPaintColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Which part of the crop window a drag is manipulating. */
private enum class CropDragMode {
    None,
    Move,
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
    Left,
    Right,
    Top,
    Bottom
}

/** The editor tool that owns the toolbar and the bottom sheet. */
private enum class EditorTool { None, Crop, Text, Sticker, Draw }

/** Smallest crop window as a fraction of the photo, so it never collapses. */
private const val MIN_CROP = 0.08f

/** Swipe-up distance that opens the filter row. */
private const val FILTER_SWIPE_DP = 48f

/** Palette used by both the text and the pen tool, like WhatsApp's swatches. */
private val TOOL_COLORS = listOf(
    Color.White,
    Color.Black,
    Color(0xFFE53935),
    Color(0xFFFB8C00),
    Color(0xFFFDD835),
    Color(0xFF43A047),
    Color(0xFF1E88E5),
    Color(0xFF8E24AA)
)

/** Four pen weights, matching WhatsApp's thickness dots. */
private val STROKE_WIDTHS = listOf(0.006f, 0.012f, 0.022f, 0.036f)

/** A compact emoji set for the sticker sheet (WhatsApp's "Emoji" tab). */
private val EDITOR_EMOJIS = listOf(
    "😀", "😂", "😍", "🥰", "😎", "🤩", "😅", "😭",
    "🙏", "👍", "👎", "❤️", "🔥", "✨", "🎉", "💯",
    "😜", "🤔", "😴", "🥳", "👌", "💪", "🌹", "⭐",
    "😇", "🤗", "😤", "🥺", "😱", "🫶", "🎯", "📌"
)

/** Font family for a [PHOTO_TEXT_FONTS] index. */
private fun editorFont(index: Int): FontFamily = when (index % PHOTO_TEXT_FONTS.size) {
    1 -> FontFamily.Serif
    2 -> FontFamily.Monospace
    3 -> FontFamily.Cursive
    else -> FontFamily.SansSerif
}

/**
 * WhatsApp's photo composer, rebuilt feature for feature.
 *
 * Every picked photo goes through this screen before it is sent. The toolbar
 * carries the same tools as WhatsApp: crop (with rotate and flip), text,
 * stickers/emoji, freehand draw with colours and weights, swipe-up filters, HD
 * quality and a view-once toggle. Multiple photos share one editor and are
 * switched with the filmstrip along the bottom.
 *
 * Edits are non-destructive: the preview draws the decoded bitmap through the
 * same crop rectangle, colour matrix and annotation coordinates the exporter
 * uses, so the sent file matches the preview exactly.
 */
@Composable
fun ChatPhotoEditorScreen(
    uris: List<Uri>,
    initialHd: Boolean,
    onClose: () -> Unit,
    onSend: (List<Pair<Uri, PhotoEdit>>, Boolean) -> Unit,
    initialCaption: String = ""
) {
    val context = LocalContext.current
    val edits = remember(uris, initialCaption) {
        mutableStateMapOf<Int, PhotoEdit>().apply {
            if (initialCaption.isNotBlank()) put(0, PhotoEdit(caption = initialCaption))
        }
    }
    val history = remember(uris) { mutableStateMapOf<Int, MutableList<PhotoEdit>>() }
    var index by remember { mutableIntStateOf(0) }
    var hd by remember { mutableStateOf(initialHd) }
    var tool by remember { mutableStateOf(EditorTool.None) }
    var filtersOpen by remember { mutableStateOf(false) }
    var selectedSticker by remember { mutableStateOf<Int?>(null) }
    var strokeWidth by remember { mutableStateOf(STROKE_WIDTHS[1]) }
    var toolColor by remember { mutableStateOf(TOOL_COLORS.first()) }
    var cropSnapshot by remember { mutableStateOf<PhotoEdit?>(null) }

    // This screen runs inside its own dialog window. ADJUST_NOTHING stops the
    // window from resizing or panning when the IME opens, so the photo stays
    // pinned exactly where it was; only the bottom bar is lifted, via the IME
    // insets applied to that bar below.
    val view = LocalView.current
    DisposableEffect(view) {
        val provider = view as? DialogWindowProvider
            ?: view.parent as? DialogWindowProvider
        provider?.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        )
        onDispose { }
    }

    val safeIndex = index.coerceIn(0, (uris.size - 1).coerceAtLeast(0))
    val currentUri = uris.getOrNull(safeIndex)
    val edit = edits[safeIndex] ?: PhotoEdit()
    val cropping = tool == EditorTool.Crop

    fun pushHistory() {
        val list = history.getOrPut(safeIndex) { mutableListOf() }
        list.add(edit)
        if (list.size > 40) list.removeAt(0)
        history[safeIndex] = list
    }

    fun update(record: Boolean = true, transform: (PhotoEdit) -> PhotoEdit) {
        if (record) pushHistory()
        edits[safeIndex] = transform(edits[safeIndex] ?: PhotoEdit())
    }

    fun undo() {
        val list = history[safeIndex] ?: return
        if (list.isEmpty()) return
        edits[safeIndex] = list.removeAt(list.lastIndex)
        history[safeIndex] = list
        selectedSticker = null
    }

    fun setTool(next: EditorTool) {
        if (next == EditorTool.Crop && tool != EditorTool.Crop) {
            cropSnapshot = edit
        }
        if (tool == EditorTool.Crop && next != EditorTool.Crop) {
            cropSnapshot = null
        }
        if (next != EditorTool.Text && next != EditorTool.Sticker) selectedSticker = null
        filtersOpen = false
        tool = next
    }

    fun addText() {
        val sticker = PhotoSticker(
            text = "",
            x = 0.5f,
            y = 0.5f,
            colorArgb = toolColor.toArgb()
        )
        update(transform = { it.copy(stickers = it.stickers + sticker) })
        selectedSticker = edit.stickers.size
        setTool(EditorTool.Text)
    }

    fun addEmoji(emoji: String) {
        val sticker = PhotoSticker(
            text = emoji,
            emoji = true,
            x = 0.5f,
            y = 0.5f,
            scale = 1.4f
        )
        update(transform = { it.copy(stickers = it.stickers + sticker) })
        selectedSticker = edit.stickers.size
        setTool(EditorTool.Sticker)
    }

    fun updateSticker(stickerIndex: Int, block: (PhotoSticker) -> PhotoSticker) {
        update(record = false) { e ->
            val list = e.stickers.toMutableList()
            val item = list.getOrNull(stickerIndex) ?: return@update e
            list[stickerIndex] = block(item)
            e.copy(stickers = list)
        }
    }

    fun removeSticker(stickerIndex: Int) {
        update { e ->
            val list = e.stickers.toMutableList()
            if (stickerIndex in list.indices) list.removeAt(stickerIndex)
            e.copy(stickers = list)
        }
        selectedSticker = null
    }

    // Decode the current photo (and bake in rotation/flip) for the preview.
    val preview by produceState<Bitmap?>(null, currentUri, edit.rotation, edit.flipH) {
        val uri = currentUri
        if (uri == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val bitmap = decodeScaled(context, uri, 1600) ?: return@withContext null
            if (edit.rotation % 360 != 0 || edit.flipH) {
                val matrix = Matrix().apply {
                    if (edit.rotation % 360 != 0) postRotate((edit.rotation % 360).toFloat())
                    if (edit.flipH) postScale(-1f, 1f)
                }
                val out = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (out !== bitmap) bitmap.recycle()
                out
            } else {
                bitmap
            }
        }
    }

    val measurer = rememberTextMeasurer()
    // Focused as soon as the text tool opens, so a tap on "Add text" starts
    // typing immediately, like WhatsApp.
    val textFocus = remember { FocusRequester() }
    LaunchedEffect(tool, selectedSticker) {
        if (tool == EditorTool.Text) {
            runCatching { textFocus.requestFocus() }
        }
    }
    // Live bounding boxes of placed annotations, refreshed by the canvas and
    // read by the gesture handlers for hit-testing.
    val stickerBoxes = remember { HashMap<Int, Rect>() }

    val bottomInset = when {
        cropping -> 96.dp
        tool == EditorTool.Text || tool == EditorTool.Sticker || tool == EditorTool.Draw -> 190.dp
        else -> if (uris.size > 1) 210.dp else 154.dp
    }

    // Where the photo sits inside a canvas of [canvasSize]. The painter and the
    // gesture handlers both call this, so a touch always lands on the pixels the
    // user sees — including after a crop, which shrinks the drawn frame.
    fun imageRect(
        canvasW: Float,
        canvasH: Float,
        bitmap: Bitmap,
        cropMode: Boolean
    ): Rect {
        val e = edits[safeIndex] ?: PhotoEdit()
        val srcW: Int
        val srcH: Int
        if (cropMode) {
            srcW = bitmap.width
            srcH = bitmap.height
        } else {
            srcW = (bitmap.width * (e.cropRight - e.cropLeft))
                .roundToInt().coerceIn(1, bitmap.width)
            srcH = (bitmap.height * (e.cropBottom - e.cropTop))
                .roundToInt().coerceIn(1, bitmap.height)
        }
        val s = min(canvasW / srcW, canvasH / srcH)
        val w = srcW * s
        val h = srcH * s
        val left = (canvasW - w) / 2f
        val top = (canvasH - h) / 2f
        return Rect(left, top, left + w, top + h)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // ---- Image area ----
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 56.dp, bottom = bottomInset)
        ) {
            val bitmap = preview
            if (bitmap != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        // Crop handles.
                        .pointerInput(cropping, bitmap) {
                            if (!cropping) return@pointerInput
                            val touchSlop = 26.dp.toPx()
                            var mode = CropDragMode.None

                            val canvas = size
                            val frame = imageRect(
                                canvas.width.toFloat(),
                                canvas.height.toFloat(),
                                bitmap,
                                cropMode = true
                            )
                            val drawW = frame.width
                            val drawH = frame.height

                            fun cropRect(): Rect {
                                val e = edits[safeIndex] ?: PhotoEdit()
                                return Rect(
                                    frame.left + e.cropLeft * drawW,
                                    frame.top + e.cropTop * drawH,
                                    frame.left + e.cropRight * drawW,
                                    frame.top + e.cropBottom * drawH
                                )
                            }

                            fun hitTest(p: Offset): CropDragMode {
                                val c = cropRect()
                                val nearLeft = abs(p.x - c.left) <= touchSlop
                                val nearRight = abs(p.x - c.right) <= touchSlop
                                val nearTop = abs(p.y - c.top) <= touchSlop
                                val nearBottom = abs(p.y - c.bottom) <= touchSlop
                                val insideX = p.x >= c.left - touchSlop && p.x <= c.right + touchSlop
                                val insideY = p.y >= c.top - touchSlop && p.y <= c.bottom + touchSlop

                                return when {
                                    nearLeft && nearTop -> CropDragMode.TopLeft
                                    nearRight && nearTop -> CropDragMode.TopRight
                                    nearLeft && nearBottom -> CropDragMode.BottomLeft
                                    nearRight && nearBottom -> CropDragMode.BottomRight
                                    nearLeft && insideY -> CropDragMode.Left
                                    nearRight && insideY -> CropDragMode.Right
                                    nearTop && insideX -> CropDragMode.Top
                                    nearBottom && insideX -> CropDragMode.Bottom
                                    p.x > c.left && p.x < c.right &&
                                        p.y > c.top && p.y < c.bottom -> CropDragMode.Move
                                    else -> CropDragMode.None
                                }
                            }

                            detectDragGestures(
                                onDragStart = { offset -> mode = hitTest(offset) },
                                onDragEnd = { mode = CropDragMode.None },
                                onDragCancel = { mode = CropDragMode.None },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (mode == CropDragMode.None) return@detectDragGestures
                                    val current = edits[safeIndex] ?: PhotoEdit()
                                    // Canvas pixels -> normalized fraction of the
                                    // displayed photo, matching the exporter.
                                    val dx = dragAmount.x / drawW
                                    val dy = dragAmount.y / drawH

                                    var l = current.cropLeft
                                    var t = current.cropTop
                                    var r = current.cropRight
                                    var b = current.cropBottom

                                    when (mode) {
                                        CropDragMode.Move -> {
                                            val w = r - l
                                            val h = b - t
                                            l = (l + dx).coerceIn(0f, 1f - w)
                                            t = (t + dy).coerceIn(0f, 1f - h)
                                            r = l + w
                                            b = t + h
                                        }
                                        CropDragMode.Left,
                                        CropDragMode.TopLeft,
                                        CropDragMode.BottomLeft ->
                                            l = (l + dx).coerceIn(0f, r - MIN_CROP)
                                        CropDragMode.Right,
                                        CropDragMode.TopRight,
                                        CropDragMode.BottomRight ->
                                            r = (r + dx).coerceIn(l + MIN_CROP, 1f)
                                        else -> Unit
                                    }
                                    when (mode) {
                                        CropDragMode.Top,
                                        CropDragMode.TopLeft,
                                        CropDragMode.TopRight ->
                                            t = (t + dy).coerceIn(0f, b - MIN_CROP)
                                        CropDragMode.Bottom,
                                        CropDragMode.BottomLeft,
                                        CropDragMode.BottomRight ->
                                            b = (b + dy).coerceIn(t + MIN_CROP, 1f)
                                        else -> Unit
                                    }

                                    edits[safeIndex] = current.copy(
                                        cropLeft = l,
                                        cropTop = t,
                                        cropRight = r,
                                        cropBottom = b
                                    )
                                }
                            )
                        }
                        // Freehand drawing.
                        .pointerInput(tool, safeIndex, bitmap) {
                            if (tool != EditorTool.Draw) return@pointerInput

                            // Strokes are stored in the frame the user draws on,
                            // which is the cropped photo once a crop is applied.
                            fun normalized(p: Offset): Pair<Float, Float> {
                                val frame = imageRect(
                                    size.width.toFloat(),
                                    size.height.toFloat(),
                                    bitmap,
                                    cropMode = false
                                )
                                return Pair(
                                    ((p.x - frame.left) / frame.width).coerceIn(0f, 1f),
                                    ((p.y - frame.top) / frame.height).coerceIn(0f, 1f)
                                )
                            }

                            detectDragGestures(
                                onDragStart = { start ->
                                    pushHistory()
                                    val (nx, ny) = normalized(start)
                                    val stroke = PhotoStroke(
                                        points = listOf(nx, ny),
                                        colorArgb = toolColor.toArgb(),
                                        width = strokeWidth
                                    )
                                    val current = edits[safeIndex] ?: PhotoEdit()
                                    edits[safeIndex] = current.copy(strokes = current.strokes + stroke)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val current = edits[safeIndex] ?: PhotoEdit()
                                    if (current.strokes.isEmpty()) return@detectDragGestures
                                    val (nx, ny) = normalized(change.position)
                                    val strokes = current.strokes.toMutableList()
                                    val last = strokes.last()
                                    strokes[strokes.lastIndex] = last.copy(points = last.points + nx + ny)
                                    edits[safeIndex] = current.copy(strokes = strokes)
                                }
                            )
                        }
                        // Tap an annotation to select it.
                        .pointerInput(tool, safeIndex) {
                            if (tool != EditorTool.Text && tool != EditorTool.Sticker) return@pointerInput
                            detectTapGestures { tap ->
                                val hit = stickerBoxes.entries
                                    .filter { it.value.contains(tap) }
                                    .minByOrNull { it.key }
                                // Prefer the topmost overlap: the newest sticker.
                                val topmost = stickerBoxes.entries
                                    .filter { it.value.contains(tap) }
                                    .maxByOrNull { it.key }
                                selectedSticker = (topmost ?: hit)?.key
                            }
                        }
                        // Drag / pinch / rotate the selected annotation.
                        .pointerInput(tool, safeIndex, selectedSticker) {
                            if (tool != EditorTool.Text && tool != EditorTool.Sticker) return@pointerInput
                            detectTransformGestures { _, pan, zoom, rotation ->
                                val idx = selectedSticker ?: return@detectTransformGestures
                                val frame = imageRect(
                                    size.width.toFloat(),
                                    size.height.toFloat(),
                                    bitmap,
                                    cropMode = false
                                )
                                updateSticker(idx) { s ->
                                    s.copy(
                                        x = (s.x + pan.x / frame.width).coerceIn(0f, 1f),
                                        y = (s.y + pan.y / frame.height).coerceIn(0f, 1f),
                                        scale = (s.scale * zoom).coerceIn(0.25f, 6f),
                                        rotation = s.rotation + rotation
                                    )
                                }
                            }
                        }
                        // Swipe up anywhere on the photo opens the filter row.
                        .pointerInput(tool, safeIndex) {
                            if (tool != EditorTool.None) return@pointerInput
                            var total = 0f
                            detectDragGestures(
                                onDragStart = { total = 0f },
                                onDragEnd = {
                                    if (total < -FILTER_SWIPE_DP * 3f) filtersOpen = true
                                },
                                onDrag = { change, drag ->
                                    total += drag.y
                                    change.consume()
                                }
                            )
                        }
                ) {
                    val image = bitmap.asImageBitmap()
                    val e = edits[safeIndex] ?: PhotoEdit()
                    val filter = ColorFilter.colorMatrix(ColorMatrix(photoFilterMatrix(e.filter)))

                    // Crop mode edits the whole frame; otherwise the preview
                    // shows exactly the cropped result that will be exported.
                    val srcLeft: Int
                    val srcTop: Int
                    val srcW: Int
                    val srcH: Int
                    if (cropping) {
                        srcLeft = 0
                        srcTop = 0
                        srcW = bitmap.width
                        srcH = bitmap.height
                    } else {
                        srcLeft = (e.cropLeft * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
                        srcTop = (e.cropTop * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
                        srcW = (bitmap.width * (e.cropRight - e.cropLeft))
                            .roundToInt().coerceIn(1, bitmap.width - srcLeft)
                        srcH = (bitmap.height * (e.cropBottom - e.cropTop))
                            .roundToInt().coerceIn(1, bitmap.height - srcTop)
                    }

                    val frame = imageRect(size.width, size.height, bitmap, cropping)
                    val imgW = frame.width
                    val imgH = frame.height
                    val imgLeft = frame.left
                    val imgTop = frame.top

                    drawImage(
                        image = image,
                        srcOffset = IntOffset(srcLeft, srcTop),
                        srcSize = IntSize(srcW, srcH),
                        dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                        dstSize = IntSize(imgW.roundToInt(), imgH.roundToInt()),
                        filterQuality = FilterQuality.High,
                        colorFilter = filter
                    )

                    // Annotations are drawn in the cropped frame's coordinates.
                    val shortEdge = min(imgW, imgH)
                    e.strokes.forEach { stroke ->
                        if (stroke.points.size < 4) return@forEach
                        val points = stroke.points
                        var i = 0
                        var prev = Offset(
                            imgLeft + points[0] * imgW,
                            imgTop + points[1] * imgH
                        )
                        i = 2
                        while (i + 1 < points.size) {
                            val next = Offset(
                                imgLeft + points[i] * imgW,
                                imgTop + points[i + 1] * imgH
                            )
                            drawLine(
                                color = Color(stroke.colorArgb),
                                start = prev,
                                end = next,
                                strokeWidth = (stroke.width * shortEdge).coerceAtLeast(1f)
                            )
                            prev = next
                            i += 2
                        }
                    }

                    e.stickers.forEachIndexed { stickerIndex, sticker ->
                        if (sticker.text.isBlank()) return@forEachIndexed
                        val baseSize = shortEdge *
                            if (sticker.emoji) EMOJI_BASE_FRACTION else TEXT_BASE_FRACTION
                        val fontPx = (baseSize * sticker.scale).coerceAtLeast(1f)
                        val layout = measurer.measure(
                            AnnotatedString(sticker.text),
                            style = TextStyle(
                                color = Color(photoTextPaintColor(sticker)),
                                fontSize = fontPx.toSp(),
                                fontFamily = editorFont(sticker.font),
                                fontWeight = if (sticker.background) FontWeight.SemiBold
                                else FontWeight.Normal
                            )
                        )
                        val cx = imgLeft + sticker.x * imgW
                        val cy = imgTop + sticker.y * imgH
                        val halfW = layout.size.width / 2f
                        val halfH = layout.size.height / 2f
                        rotate(sticker.rotation, Offset(cx, cy)) {
                            if (sticker.background) {
                                val pad = fontPx * 0.28f
                                drawRoundRect(
                                    color = Color(sticker.colorArgb),
                                    topLeft = Offset(cx - halfW - pad, cy - halfH - pad),
                                    size = Size(
                                        layout.size.width + pad * 2,
                                        layout.size.height + pad * 2
                                    ),
                                    cornerRadius = CornerRadius(pad, pad)
                                )
                            }
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(cx - halfW, cy - halfH)
                            )
                        }
                        stickerBoxes[stickerIndex] = Rect(
                            cx - halfW,
                            cy - halfH,
                            cx + halfW,
                            cy + halfH
                        )
                        if (selectedSticker == stickerIndex) {
                            drawRect(
                                color = Color.White.copy(alpha = 0.8f),
                                topLeft = Offset(cx - halfW - 6.dp.toPx(), cy - halfH - 6.dp.toPx()),
                                size = Size(
                                    layout.size.width + 12.dp.toPx(),
                                    layout.size.height + 12.dp.toPx()
                                ),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }

                    if (cropping) {
                        val cLeft = imgLeft + e.cropLeft * imgW
                        val cTop = imgTop + e.cropTop * imgH
                        val cRight = imgLeft + e.cropRight * imgW
                        val cBottom = imgTop + e.cropBottom * imgH

                        // Dim everything outside the crop window.
                        val shade = Color.Black.copy(alpha = 0.55f)
                        drawRect(
                            shade,
                            topLeft = Offset(0f, 0f),
                            size = Size(size.width, cTop.coerceAtLeast(0f))
                        )
                        drawRect(
                            shade,
                            topLeft = Offset(0f, cBottom),
                            size = Size(size.width, (size.height - cBottom).coerceAtLeast(0f))
                        )
                        drawRect(
                            shade,
                            topLeft = Offset(0f, cTop),
                            size = Size(cLeft.coerceAtLeast(0f), (cBottom - cTop).coerceAtLeast(0f))
                        )
                        drawRect(
                            shade,
                            topLeft = Offset(cRight, cTop),
                            size = Size((size.width - cRight).coerceAtLeast(0f), (cBottom - cTop).coerceAtLeast(0f))
                        )

                        // Crop border.
                        drawRect(
                            color = Color.White.copy(alpha = 0.9f),
                            topLeft = Offset(cLeft, cTop),
                            size = Size(
                                (cRight - cLeft).coerceAtLeast(0f),
                                (cBottom - cTop).coerceAtLeast(0f)
                            ),
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Corner handles: thick L-brackets, like WhatsApp.
                        val arm = 20.dp.toPx()
                        val thick = 4.dp.toPx()
                        drawRect(Color.White, topLeft = Offset(cLeft, cTop), size = Size(arm, thick))
                        drawRect(Color.White, topLeft = Offset(cLeft, cTop), size = Size(thick, arm))
                        drawRect(Color.White, topLeft = Offset(cRight - arm, cTop), size = Size(arm, thick))
                        drawRect(Color.White, topLeft = Offset(cRight - thick, cTop), size = Size(thick, arm))
                        drawRect(Color.White, topLeft = Offset(cLeft, cBottom - thick), size = Size(arm, thick))
                        drawRect(Color.White, topLeft = Offset(cLeft, cBottom - arm), size = Size(thick, arm))
                        drawRect(Color.White, topLeft = Offset(cRight - arm, cBottom - thick), size = Size(arm, thick))
                        drawRect(Color.White, topLeft = Offset(cRight - thick, cBottom - arm), size = Size(thick, arm))

                        // Edge handles: short bars at each midpoint.
                        val bar = 22.dp.toPx()
                        drawRect(
                            Color.White,
                            topLeft = Offset((cLeft + cRight) / 2f - bar / 2f, cTop - thick / 2f),
                            size = Size(bar, thick)
                        )
                        drawRect(
                            Color.White,
                            topLeft = Offset((cLeft + cRight) / 2f - bar / 2f, cBottom - thick / 2f),
                            size = Size(bar, thick)
                        )
                        drawRect(
                            Color.White,
                            topLeft = Offset(cLeft - thick / 2f, (cTop + cBottom) / 2f - bar / 2f),
                            size = Size(thick, bar)
                        )
                        drawRect(
                            Color.White,
                            topLeft = Offset(cRight - thick / 2f, (cTop + cBottom) / 2f - bar / 2f),
                            size = Size(thick, bar)
                        )

                        // Rule-of-thirds grid, WhatsApp's framing guide.
                        val grid = Color.White.copy(alpha = 0.45f)
                        val gridWidth = 1.dp.toPx()
                        val gridW = cRight - cLeft
                        val gridH = cBottom - cTop
                        for (i in 1..2) {
                            val x = cLeft + gridW * i / 3f
                            drawRect(
                                grid,
                                topLeft = Offset(x - gridWidth / 2f, cTop),
                                size = Size(gridWidth, gridH)
                            )
                            val y = cTop + gridH * i / 3f
                            drawRect(
                                grid,
                                topLeft = Offset(cLeft, y - gridWidth / 2f),
                                size = Size(gridW, gridWidth)
                            )
                        }
                    }
                }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            }
        }

        // ---- Top bar ----
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (cropping) {
                        // Cancel restores the crop the user started from,
                        // exactly like WhatsApp's X in crop mode.
                        cropSnapshot?.let { snap ->
                            update(record = false) {
                                it.copy(
                                    cropLeft = snap.cropLeft,
                                    cropTop = snap.cropTop,
                                    cropRight = snap.cropRight,
                                    cropBottom = snap.cropBottom
                                )
                            }
                        }
                        setTool(EditorTool.None)
                    } else if (tool != EditorTool.None) {
                        setTool(EditorTool.None)
                    } else {
                        onClose()
                    }
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (tool == EditorTool.None) "Close" else "Cancel",
                    tint = Color.White
                )
            }

            Spacer(Modifier.weight(1f))

            val undoSize = history[safeIndex]?.size ?: 0
            if (undoSize > 0) {
                IconButton(onClick = { undo() }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Undo,
                        contentDescription = "Undo",
                        tint = Color.White
                    )
                }
            }

            if (!cropping) {
                // HD quality chip.
                Box(
                    modifier = Modifier
                        .padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (hd) Mint else Color.White.copy(alpha = 0.14f))
                        .clickable { hd = !hd }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "HD",
                        color = if (hd) Color.Black else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // View-once toggle: WhatsApp's circled "1".
                Box(
                    modifier = Modifier
                        .padding(horizontal = 1.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (edit.viewOnce) Mint else Color.White.copy(alpha = 0.10f))
                        .border(
                            width = 1.5.dp,
                            color = if (edit.viewOnce) Mint else Color.White.copy(alpha = 0.85f),
                            shape = CircleShape
                        )
                        .clickable {
                            val next = !edit.viewOnce
                            update { it.copy(viewOnce = next) }
                            Toast.makeText(
                                context,
                                if (next) "Photo set to view once" else "Photo set to view normally",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        color = if (edit.viewOnce) Color.Black else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Tool buttons. Crop mode hides them so the frame has room.
            if (!cropping) {
                IconButton(onClick = { setTool(EditorTool.Crop) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Crop, contentDescription = "Crop", tint = Color.White)
                }
                IconButton(onClick = { addText() }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Filled.TextFields,
                        contentDescription = "Add text",
                        tint = if (tool == EditorTool.Text) Mint else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        if (tool == EditorTool.Sticker) setTool(EditorTool.None)
                        else setTool(EditorTool.Sticker)
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.EmojiEmotions,
                        contentDescription = "Add sticker or emoji",
                        tint = if (tool == EditorTool.Sticker) Mint else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        if (tool == EditorTool.Draw) setTool(EditorTool.None)
                        else setTool(EditorTool.Draw)
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.Brush,
                        contentDescription = "Draw",
                        tint = if (tool == EditorTool.Draw) Mint else Color.White
                    )
                }
                IconButton(
                    onClick = { filtersOpen = !filtersOpen },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.PhotoFilter,
                        contentDescription = "Filters",
                        tint = if (filtersOpen || edit.filter != 0) Mint else Color.White
                    )
                }
            }
        }

        // ---- Bottom sheet: crop chrome, tool options, or caption + send ----
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.72f))
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            when {
                cropping -> {
                    // WhatsApp's crop chrome: reset on the left, rotate/flip in
                    // the middle, confirm on the right.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            update {
                                it.copy(
                                    cropLeft = 0f,
                                    cropTop = 0f,
                                    cropRight = 1f,
                                    cropBottom = 1f
                                )
                            }
                        }) {
                            Text(
                                text = "Reset",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { update { it.copy(rotation = (it.rotation + 90) % 360) } }) {
                            Icon(Icons.Filled.RotateRight, contentDescription = "Rotate", tint = Color.White)
                        }
                        IconButton(onClick = { update { it.copy(flipH = !it.flipH) } }) {
                            Icon(Icons.Filled.Flip, contentDescription = "Flip", tint = Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Mint)
                                .clickable { setTool(EditorTool.None) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Confirm crop",
                                tint = Color.Black,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                tool == EditorTool.Text -> {
                    val sticker = selectedSticker?.let { edit.stickers.getOrNull(it) }
                    CaptionField(
                        value = sticker?.text.orEmpty(),
                        placeholder = "Add text",
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = textFocus,
                        onValueChange = { value ->
                            val idx = selectedSticker ?: return@CaptionField
                            updateSticker(idx) { it.copy(text = value) }
                        },
                        onDone = {
                            val idx = selectedSticker
                            if (idx != null && edit.stickers.getOrNull(idx)?.text.isNullOrBlank()) {
                                removeSticker(idx)
                            }
                            setTool(EditorTool.None)
                        },
                        doneLabel = "Done"
                    )
                    Spacer(Modifier.height(10.dp))
                    TextColorRow(
                        selected = sticker?.let { Color(it.colorArgb) } ?: toolColor,
                        background = sticker?.background == true,
                        onColor = { color ->
                            toolColor = color
                            val idx = selectedSticker ?: return@TextColorRow
                            updateSticker(idx) { it.copy(colorArgb = color.toArgb()) }
                        },
                        onBackground = {
                            val idx = selectedSticker ?: return@TextColorRow
                            updateSticker(idx) { it.copy(background = !it.background) }
                        },
                        onFont = {
                            val idx = selectedSticker ?: return@TextColorRow
                            updateSticker(idx) { it.copy(font = it.font + 1) }
                        },
                        onDelete = { selectedSticker?.let { removeSticker(it) } }
                    )
                }

                tool == EditorTool.Sticker -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Emoji",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.weight(1f))
                        if (selectedSticker != null) {
                            IconButton(onClick = { selectedSticker?.let { removeSticker(it) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove sticker", tint = Color.White)
                            }
                        }
                        TextButton(onClick = { setTool(EditorTool.None) }) {
                            Text("Done", color = Mint, fontWeight = FontWeight.Bold)
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(8),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(118.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(EDITOR_EMOJIS) { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { addEmoji(emoji) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }

                tool == EditorTool.Draw -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Draw",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { undo() }) {
                            Icon(Icons.Filled.Undo, contentDescription = "Undo stroke", tint = Color.White)
                        }
                        TextButton(onClick = { setTool(EditorTool.None) }) {
                            Text("Done", color = Mint, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        STROKE_WIDTHS.forEach { width ->
                            val selected = width == strokeWidth
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { strokeWidth = width },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size((7 + width * 400).dp.coerceAtMost(24.dp))
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(TOOL_COLORS.size) { i ->
                            val color = TOOL_COLORS[i]
                            ColorSwatch(
                                color = color,
                                selected = color == toolColor,
                                onClick = { toolColor = color }
                            )
                        }
                    }
                }

                else -> {
                    if (uris.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            itemsIndexed(uris) { i, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (i == safeIndex) 2.dp else 1.dp,
                                            color = if (i == safeIndex) Mint else Color.White.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable { index = i; setTool(EditorTool.None) }
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Photo ${i + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CaptionField(
                            value = edit.caption,
                            placeholder = "Add a caption…",
                            modifier = Modifier.weight(1f),
                            onValueChange = { value ->
                                update(record = false) { it.copy(caption = value) }
                            },
                            onDone = { }
                        )
                        Spacer(Modifier.width(8.dp))
                        if (edit.viewOnce) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "1",
                                    color = Color.Black,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Mint)
                                .clickable {
                                    val payload = uris.mapIndexed { i, uri ->
                                        uri to (edits[i] ?: PhotoEdit())
                                    }
                                    onSend(payload, hd)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Send,
                                contentDescription = "Send",
                                tint = Color.Black,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }

        // ---- Filters strip (swipe up on the photo, or the filter button) ----
        if (filtersOpen && tool == EditorTool.None) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.9f))
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = bottomInset + 6.dp, top = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { filtersOpen = false }) {
                        Text("Done", color = Mint, fontWeight = FontWeight.Bold)
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(PHOTO_FILTERS) { i, _ ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (edit.filter == i) 2.dp else 1.dp,
                                        color = if (edit.filter == i) Mint else Color.White.copy(alpha = 0.3f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        update { e -> e.copy(filter = i) }
                                    }
                            ) {
                                val bitmap = preview
                                if (bitmap != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        colorFilter = ColorFilter.colorMatrix(
                                            ColorMatrix(photoFilterMatrix(i))
                                        ),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = filterLabel(i),
                                color = if (edit.filter == i) Mint else Color.White.copy(alpha = 0.8f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }

}

/** Display label for a filter index. */
private fun filterLabel(index: Int): String = when (index) {
    0 -> "Original"
    1 -> "Warm"
    2 -> "Cool"
    3 -> "Mono"
    4 -> "Fade"
    5 -> "Vivid"
    else -> ""
}

/** Caption/text field shared by the caption bar and the text tool. */
@Composable
private fun CaptionField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String? = null,
    focusRequester: FocusRequester? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                cursorBrush = SolidColor(Mint),
                maxLines = 4,
                keyboardOptions = KeyboardOptions.Default,
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = if (focusRequester != null) {
                    Modifier.fillMaxWidth().focusRequester(focusRequester)
                } else {
                    Modifier.fillMaxWidth()
                }
            )
        }
        if (doneLabel != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onDone) {
                Text(doneLabel, color = Mint, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Colour swatches plus the text-specific options (font, background, delete). */
@Composable
private fun TextColorRow(
    selected: Color,
    background: Boolean,
    onColor: (Color) -> Unit,
    onBackground: () -> Unit,
    onFont: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(TOOL_COLORS.size) { i ->
                val color = TOOL_COLORS[i]
                ColorSwatch(
                    color = color,
                    selected = color == selected,
                    onClick = { onColor(color) }
                )
            }
        }
        TextButton(onClick = onBackground) {
            Text(
                text = "T",
                color = if (background) Color.Black else Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (background) Color.White else Color.Transparent)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        TextButton(onClick = onFont) {
            Text("Aa", color = Color.White, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete text", tint = Color.White)
        }
    }
}

/** One round colour swatch with a selection ring. */
@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .padding(3.dp)
            .clip(CircleShape)
            .background(color)
            .clickable { onClick() }
    )
}
