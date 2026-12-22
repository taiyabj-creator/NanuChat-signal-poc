package com.nanu.chat.signalpoc.ui.component

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nanu.chat.signalpoc.ui.signal.bubble.AmoledWallpaperFilter
import com.nanu.chat.signalpoc.ui.util.decodeScaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * WhatsApp's wallpaper cropper.
 *
 * The visible frame is the whole screen, so whatever the user keeps is exactly
 * what fills the conversation: drag to reposition, pinch to zoom, then Set.
 * The photo is exported at the device's own resolution into the app's private
 * `wallpapers/` folder, so the chat never rescales it on every frame.
 *
 * [initialAmoled] restores the "AMOLED black" grade when the user re-crops an
 * existing photo wallpaper.
 */
@Composable
fun WallpaperCropDialog(
    uri: Uri,
    initialAmoled: Boolean,
    onCancel: () -> Unit,
    onDone: (File, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var frame by remember { mutableStateOf(IntSize.Zero) }
    var amoled by remember { mutableStateOf(initialAmoled) }

    LaunchedEffect(uri) {
        val decoded = withContext(Dispatchers.IO) { decodeScaled(context, uri, 2600) }
        bitmap = decoded
        failed = decoded == null
    }

    val photo = bitmap
    val frameW = frame.width.toFloat()
    val frameH = frame.height.toFloat()
    val coverScale = remember(photo, frame) {
        if (photo == null || frame.width == 0) 1f
        else max(frameW / photo.width, frameH / photo.height)
    }

    fun clamp(next: Offset, nextScale: Float): Offset {
        if (photo == null || frame.width == 0) return Offset.Zero
        val shownW = photo.width * coverScale * nextScale
        val shownH = photo.height * coverScale * nextScale
        val maxX = ((shownW - frameW) / 2f).coerceAtLeast(0f)
        val maxY = ((shownH - frameH) / 2f).coerceAtLeast(0f)
        return Offset(next.x.coerceIn(-maxX, maxX), next.y.coerceIn(-maxY, maxY))
    }

    Dialog(
        onDismissRequest = { if (!saving) onCancel() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { size ->
                    frame = size
                    offset = clamp(offset, scale)
                }
        ) {
            if (photo != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(photo, frame) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 5f)
                                scale = next
                                offset = clamp(offset + pan, next)
                            }
                        }
                ) {
                    val densityScale = coverScale * scale
                    val drawW = photo.width * densityScale
                    val drawH = photo.height * densityScale
                    val left = (size.width - drawW) / 2f + offset.x
                    val top = (size.height - drawH) / 2f + offset.y
                    drawImage(
                        image = photo.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(photo.width, photo.height),
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt()),
                        filterQuality = FilterQuality.High,
                        colorFilter = if (amoled) AmoledWallpaperFilter else null
                    )
                }
            }

            // Rule-of-thirds guides, faint like WhatsApp's crop overlay.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val ink = Color.White.copy(alpha = 0.16f)
                val stroke = 1.dp.toPx()
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(ink, Offset(x, 0f), Offset(x, size.height), stroke)
                    drawLine(ink, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }

            if (failed) {
                Text(
                    text = "Could not load that photo",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Top bar: close, title, confirm.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (!saving) onCancel() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    text = "Wallpaper",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (saving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .size(22.dp)
                    )
                } else {
                    IconButton(
                        onClick = {
                            if (photo == null || frame.width == 0) {
                                onCancel()
                                return@IconButton
                            }
                            saving = true
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    exportWallpaper(context, photo, frame, coverScale, scale, offset)
                                }
                                saving = false
                                if (file != null) onDone(file, amoled) else onCancel()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Set wallpaper",
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom bar: AMOLED grade + gesture hint.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (amoled) Color.White.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.10f)
                        )
                        .clickable { amoled = !amoled }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "AMOLED black",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (amoled) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
                Text(
                    text = "Drag • Pinch",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * Cuts the visible frame out of the source bitmap and writes it at screen
 * resolution. Returns the written file, or null when the export failed.
 */
private fun exportWallpaper(
    context: android.content.Context,
    source: Bitmap,
    frame: IntSize,
    coverScale: Float,
    scale: Float,
    offset: Offset
): File? = try {
    val densityScale = coverScale * scale
    val cropW = (frame.width / densityScale).roundToInt().coerceIn(1, source.width)
    val cropH = (frame.height / densityScale).roundToInt().coerceIn(1, source.height)
    val cropLeft = ((source.width - cropW) / 2f - offset.x / densityScale)
        .roundToInt()
        .coerceIn(0, source.width - cropW)
    val cropTop = ((source.height - cropH) / 2f - offset.y / densityScale)
        .roundToInt()
        .coerceIn(0, source.height - cropH)

    val cropped = Bitmap.createBitmap(source, cropLeft, cropTop, cropW, cropH)
    val metrics = context.resources.displayMetrics
    val targetW = metrics.widthPixels.coerceAtLeast(1)
    val targetH = metrics.heightPixels.coerceAtLeast(1)
    val scaled = if (cropped.width == targetW && cropped.height == targetH) {
        cropped
    } else {
        Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }

    val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
    dir.listFiles()?.forEach { runCatching { it.delete() } }
    val out = File(dir, "wallpaper-${System.currentTimeMillis()}.jpg")
    out.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    // The caller still owns [source]; only recycle copies made here.
    if (scaled !== source) scaled.recycle()
    if (cropped !== source && cropped !== scaled) cropped.recycle()
    out
} catch (e: Exception) {
    null
}
