package com.nanu.chat.signalpoc.ui.screen

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Result returned by the pre-send video editor. */
data class VideoReviewResult(
    val uris: List<Uri>,
    val caption: String,
    val hd: Boolean
)

private const val EDITOR_DARK_BAR = 0xFF0B141A
private const val EDITOR_CHIP = 0xFF1F2C33

/**
 * WhatsApp's video composer/editor, shown before a video picked from the
 * gallery or recorded in the camera is sent.
 *
 * It mirrors the shipping Android UI: round toolbar (close, save, HD, sticker,
 * text, draw), trim filmstrip with white handles, mute toggle, duration•size
 * pill, full-bleed preview with centre play button, caption pill and recipient
 * chip with the green circular send button. Trim/mute are applied for real
 * through a lossless MP4 remux before upload.
 */
@Composable
fun VideoReviewDialog(
    uris: List<Uri>,
    onDismiss: () -> Unit,
    onSend: (VideoReviewResult) -> Unit,
    initialHd: Boolean = false,
    initialCaption: String = "",
    recipientName: String = ""
) {
    val uri = uris.firstOrNull() ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var durationMs by remember(uri) { mutableLongStateOf(0L) }
    var sizeBytes by remember(uri) { mutableLongStateOf(0L) }
    var trimStartMs by remember(uri) { mutableLongStateOf(0L) }
    var trimEndMs by remember(uri) { mutableLongStateOf(0L) }
    var caption by remember(uri) { mutableStateOf(initialCaption) }
    var hd by remember(uri) { mutableStateOf(initialHd) }
    var muted by remember(uri) { mutableStateOf(false) }
    var textureView by remember(uri) { mutableStateOf<TextureView?>(null) }
    var playerSurface by remember(uri) { mutableStateOf<Surface?>(null) }
    var player by remember(uri) { mutableStateOf<MediaPlayer?>(null) }
    var videoWidth by remember(uri) { mutableIntStateOf(0) }
    var videoHeight by remember(uri) { mutableIntStateOf(0) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var playing by remember(uri) { mutableStateOf(false) }
    var pendingPlay by remember(uri) { mutableStateOf(false) }
    var processing by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val info = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                VideoFileEditor.setRetrieverSource(retriever, context, uri)
                val duration = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
                duration to VideoFileEditor.querySizeBytes(context, uri)
            } catch (_: Throwable) {
                0L to 0L
            } finally {
                runCatching { retriever.release() }
            }
        }
        durationMs = info.first.coerceAtLeast(0L)
        trimStartMs = 0L
        trimEndMs = durationMs
        sizeBytes = info.second
    }

    val frames by produceState<List<Bitmap>>(emptyList(), uri, durationMs) {
        if (durationMs <= 0L) return@produceState
        value = withContext(Dispatchers.IO) {
            extractVideoFrames(context, uri, durationMs)
        }
    }

    DisposableEffect(uri) {
        onDispose {
            runCatching { player?.release() }
            runCatching { playerSurface?.release() }
        }
    }

    LaunchedEffect(muted, prepared) {
        val volume = if (muted) 0f else 1f
        runCatching { player?.setVolume(volume, volume) }
    }

    LaunchedEffect(playing, prepared) {
        while (playing && prepared) {
            delay(80)
            val mp = player ?: continue
            if (durationMs > 0L && trimEndMs > trimStartMs &&
                mp.currentPosition.toLong() >= trimEndMs
            ) {
                mp.seekTo(trimStartMs.toInt().coerceAtLeast(0))
                if (playing) {
                    runCatching { mp.start() }
                }
            }
            if (prepared && !mp.isPlaying) {
                playing = false
            }
        }
    }

    val togglePlayback: () -> Unit = {
        val mp = player
        if (playing) {
            runCatching { mp?.pause() }
            playing = false
        } else if (mp == null || !prepared) {
            pendingPlay = true
        } else {
            val position = mp.currentPosition.toLong()
            val start = trimStartMs.coerceAtLeast(0L)
            val end = if (trimEndMs > start) trimEndMs else durationMs
            if (position < start || position >= end || position == 0L) {
                mp.seekTo(start.toInt())
            }
            runCatching { mp.start() }
            playing = true
        }
    }

    val preparePlayback: (SurfaceTexture) -> Unit = { surfaceTexture ->
        runCatching { player?.release() }
        runCatching { playerSurface?.release() }
        val surface = Surface(surfaceTexture)
        playerSurface = surface
        val mp = MediaPlayer()
        player = mp
        try {
            if (uri.scheme == "file" && uri.path != null) {
                mp.setDataSource(uri.path)
            } else {
                mp.setDataSource(context, uri)
            }
            mp.setSurface(surface)
            val volume = if (muted) 0f else 1f
            mp.setVolume(volume, volume)
            mp.setOnVideoSizeChangedListener { _, width, height ->
                videoWidth = width
                videoHeight = height
                textureView?.let { applyVideoTransform(it, width, height) }
            }
            mp.setOnPreparedListener { ready ->
                prepared = true
                videoWidth = ready.videoWidth
                videoHeight = ready.videoHeight
                textureView?.let { applyVideoTransform(it, videoWidth, videoHeight) }
                if (pendingPlay) {
                    pendingPlay = false
                    ready.seekTo(trimStartMs.toInt().coerceAtLeast(0))
                    runCatching { ready.start() }
                    playing = true
                } else {
                    // Render the poster frame while paused, like WhatsApp's preview.
                    runCatching { ready.seekTo(trimStartMs.toInt().coerceAtLeast(0)) }
                }
            }
            mp.setOnCompletionListener {
                playing = false
                runCatching { it.seekTo(trimStartMs.toInt().coerceAtLeast(0)) }
            }
            mp.setOnErrorListener { _, _, _ ->
                playing = false
                prepared = false
                true
            }
            mp.prepareAsync()
        } catch (_: Throwable) {
            runCatching { mp.release() }
            player = null
            prepared = false
        }
    }

    val releasePlayback: () -> Unit = {
        prepared = false
        playing = false
        runCatching { player?.release() }
        player = null
        runCatching { playerSurface?.release() }
        playerSurface = null
    }

    val hasEdits: () -> Boolean = {
        muted ||
            (durationMs > 0L && trimStartMs > 60L) ||
            (durationMs > 0L && trimEndMs > 0L && trimEndMs < durationMs - 60L)
    }

    val processVideo: suspend (Uri) -> Uri? = { source ->
        if (!hasEdits()) {
            source
        } else {
            withContext(Dispatchers.IO) {
                VideoFileEditor.applyEdits(
                    context = context,
                    input = source,
                    startMs = trimStartMs,
                    endMs = if (durationMs > 0L) trimEndMs else 0L,
                    muted = muted
                )
            }
        }
    }

    val sendNow: () -> Unit = {
        if (!processing) {
            processing = true
            scope.launch {
                val edited = processVideo(uri)
                if (edited == null) {
                    processing = false
                    Toast.makeText(
                        context,
                        "Could not edit this video",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }
                val updated = uris.toMutableList()
                if (updated.isNotEmpty()) updated[0] = edited
                processing = false
                onSend(VideoReviewResult(updated, caption.trim(), hd))
            }
        }
    }

    val saveToGallery: () -> Unit = {
        if (!processing) {
            processing = true
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    val source = if (hasEdits()) {
                        VideoFileEditor.applyEdits(
                            context = context,
                            input = uri,
                            startMs = trimStartMs,
                            endMs = if (durationMs > 0L) trimEndMs else 0L,
                            muted = muted
                        )
                    } else {
                        uri
                    }
                    source != null && VideoFileEditor.saveToGallery(context, source)
                }
                processing = false
                Toast.makeText(
                    context,
                    if (saved) "Saved to gallery" else "Could not save video",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!processing) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
        val dialogView = LocalView.current
        DisposableEffect(Unit) {
            val provider = dialogView as? DialogWindowProvider
                ?: dialogView.parent as? DialogWindowProvider
            provider?.window?.apply {
                setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
                setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                navigationBarColor = android.graphics.Color.BLACK
                statusBarColor = android.graphics.Color.BLACK
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    attributes = attributes.apply {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
            onDispose { }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Full-bleed preview, leaving the black recipient bar at the bottom.
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surface: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                preparePlayback(surface)
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surface: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                applyVideoTransform(this@apply, videoWidth, videoHeight)
                            }

                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                releasePlayback()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                        }
                        addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                            val texture = view as? TextureView ?: return@addOnLayoutChangeListener
                            applyVideoTransform(texture, videoWidth, videoHeight)
                        }
                        textureView = this
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 74.dp),
                update = { view ->
                    textureView = view
                    applyVideoTransform(view, videoWidth, videoHeight)
                }
            )

            // Centre play/pause button, visible while paused like WhatsApp.
            if (!playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .clickable(onClick = togglePlayback),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play video",
                        tint = Color.White,
                        modifier = Modifier.size(42.dp)
                    )
                }
            }

            // Top overlay: toolbar, trim timeline and mute / duration•size pills.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorRoundButton(
                        contentDescription = "Discard video",
                        onClick = { if (!processing) onDismiss() }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    EditorRoundButton(
                        contentDescription = "Save to gallery",
                        onClick = saveToGallery
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(if (hd) WaBrandGreen else Color.Black.copy(alpha = 0.42f))
                            .clickable(enabled = !processing) { hd = !hd }
                            .semantics {
                                contentDescription = if (hd) {
                                    "HD media upload quality, currently HD"
                                } else {
                                    "HD media upload quality, currently Original"
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "HD",
                            color = if (hd) Color.Black else Color.White.copy(alpha = 0.55f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = if (hd) {
                                Modifier
                            } else {
                                Modifier
                                    .border(
                                        1.5.dp,
                                        Color.White.copy(alpha = 0.5f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            }
                        )
                    }
                    EditorRoundButton(
                        contentDescription = "Add a sticker",
                        onClick = {
                            Toast.makeText(
                                context,
                                "Stickers on videos are coming soon",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEmotions,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    EditorRoundButton(
                        contentDescription = "Add text",
                        onClick = {
                            Toast.makeText(
                                context,
                                "Text on videos is coming soon",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Text(
                            text = "Aa",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    EditorRoundButton(
                        contentDescription = "Draw",
                        onClick = {
                            Toast.makeText(
                                context,
                                "Drawing on videos is coming soon",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }

                if (durationMs > 0L) {
                    VideoTrimTimeline(
                        frames = frames,
                        durationMs = durationMs,
                        trimStartMs = trimStartMs,
                        trimEndMs = trimEndMs,
                        onTrimChange = { start, end ->
                            trimStartMs = start
                            trimEndMs = end
                        },
                        onTrimFinished = { start, _ ->
                            if (prepared) {
                                runCatching { player?.seekTo(start.toInt().coerceAtLeast(0)) }
                                if (playing) runCatching { player?.start() }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 8.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .clickable(enabled = !processing) { muted = !muted }
                            .semantics {
                                contentDescription = if (muted) "Video, muted" else "Video, unmuted"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black.copy(alpha = 0.42f))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val trimmedDuration = if (durationMs > 0L) {
                            (trimEndMs - trimStartMs).coerceAtLeast(0L)
                        } else {
                            durationMs
                        }
                        Text(
                            text = "${formatGalleryDuration(trimmedDuration)} • ${formatVideoSize(sizeBytes)}",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Bottom overlay: caption pill above the black recipient/send bar.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(0xF21F2C33))
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Image,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        BasicTextField(
                            value = caption,
                            onValueChange = { caption = it },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 16.sp,
                                lineHeight = 21.sp
                            ),
                            cursorBrush = SolidColor(WaBrandGreen),
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (caption.isEmpty()) {
                                        Text(
                                            text = "Add a caption…",
                                            color = Color.White.copy(alpha = 0.55f),
                                            fontSize = 16.sp,
                                            maxLines = 1
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .background(Color(EDITOR_DARK_BAR))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (recipientName.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .widthIn(max = 260.dp)
                                .clip(RoundedCornerShape(21.dp))
                                .background(Color(EDITOR_CHIP))
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = recipientName,
                                color = Color.White,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(WaBrandGreen)
                            .clickable(enabled = !processing, onClick = sendNow)
                            .semantics { contentDescription = "Send video" },
                        contentAlignment = Alignment.Center
                    ) {
                        if (processing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = Color(0xFF0B141A),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                tint = Color(0xFF0B141A),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }

            if (processing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun EditorRoundButton(
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun VideoTrimTimeline(
    frames: List<Bitmap>,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    onTrimChange: (Long, Long) -> Unit,
    onTrimFinished: (Long, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val startState by rememberUpdatedState(trimStartMs)
    val endState by rememberUpdatedState(trimEndMs)
    val changeState by rememberUpdatedState(onTrimChange)
    val finishedState by rememberUpdatedState(onTrimFinished)

    Box(
        modifier = modifier
            .height(58.dp)
            .onGloballyPositioned { coordinates ->
                widthPx = coordinates.size.width.coerceAtLeast(1)
            }
            .pointerInput(durationMs, widthPx) {
                if (durationMs <= 0L) return@pointerInput
                var handle = -1
                var dragStart = 0L
                var dragEnd = 0L
                val minTrim = minOf(1000L, durationMs)
                detectDragGestures(
                    onDragStart = { offset ->
                        val startX = startState.toFloat() / durationMs * widthPx
                        val endX = endState.toFloat() / durationMs * widthPx
                        handle = if (abs(offset.x - startX) <= abs(offset.x - endX)) 0 else 1
                        dragStart = startState
                        dragEnd = endState
                    },
                    onDragEnd = {
                        handle = -1
                        finishedState(dragStart, dragEnd)
                    },
                    onDragCancel = {
                        handle = -1
                        finishedState(dragStart, dragEnd)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (handle < 0) return@detectDragGestures
                        val deltaMs = (dragAmount.x / widthPx.toFloat() * durationMs).roundToInt().toLong()
                        if (handle == 0) {
                            dragStart = (dragStart + deltaMs).coerceIn(
                                0L,
                                (dragEnd - minTrim).coerceAtLeast(0L)
                            )
                        } else {
                            dragEnd = (dragEnd + deltaMs).coerceIn(
                                (dragStart + minTrim).coerceAtMost(durationMs),
                                durationMs
                            )
                        }
                        changeState(dragStart, dragEnd)
                    }
                )
            }
            .semantics { contentDescription = "Trim video" }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF111B21))
        ) {
            if (frames.isEmpty()) {
                Spacer(Modifier.fillMaxSize())
            } else {
                frames.forEach { frame ->
                    Image(
                        bitmap = frame.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val startX = size.width * (trimStartMs.toFloat() / durationMs.toFloat())
            val endX = size.width * (trimEndMs.toFloat() / durationMs.toFloat())
            drawRect(
                color = Color.Black.copy(alpha = 0.52f),
                topLeft = Offset(0f, 0f),
                size = Size(startX.coerceAtLeast(0f), size.height)
            )
            drawRect(
                color = Color.Black.copy(alpha = 0.52f),
                topLeft = Offset(endX.coerceAtMost(size.width), 0f),
                size = Size((size.width - endX).coerceAtLeast(0f), size.height)
            )
            val stroke = 2.dp.toPx()
            val selectionWidth = (endX - startX).coerceAtLeast(stroke)
            drawRect(
                color = Color.White,
                topLeft = Offset(startX + stroke / 2f, stroke / 2f),
                size = Size(selectionWidth - stroke, (size.height - stroke).coerceAtLeast(0f)),
                style = Stroke(width = stroke)
            )
            val radius = 9.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = radius,
                center = Offset(startX, size.height / 2f)
            )
            drawCircle(
                color = Color.White,
                radius = radius,
                center = Offset(endX, size.height / 2f)
            )
        }
    }
}

private fun extractVideoFrames(
    context: android.content.Context,
    uri: Uri,
    durationMs: Long
): List<Bitmap> {
    val result = ArrayList<Bitmap>(9)
    val retriever = MediaMetadataRetriever()
    try {
        VideoFileEditor.setRetrieverSource(retriever, context, uri)
        val count = 9
        for (i in 0 until count) {
            val timeUs = durationMs * 1000L * i / count
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    180,
                    140
                )
            } else {
                retriever.getFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )?.let { source ->
                    if (source.width > 180 || source.height > 140) {
                        val scale = minOf(180f / source.width, 140f / source.height)
                        Bitmap.createScaledBitmap(
                            source,
                            (source.width * scale).roundToInt().coerceAtLeast(1),
                            (source.height * scale).roundToInt().coerceAtLeast(1),
                            true
                        ).also { if (it !== source) source.recycle() }
                    } else {
                        source
                    }
                }
            }
            if (frame != null) result += frame
        }
    } catch (_: Throwable) {
        // The timeline still draws the dark filmstrip frame if extraction fails.
    } finally {
        runCatching { retriever.release() }
    }
    return result
}

private fun applyVideoTransform(view: TextureView, videoWidth: Int, videoHeight: Int) {
    if (videoWidth <= 0 || videoHeight <= 0) return
    val viewWidth = view.width.toFloat()
    val viewHeight = view.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f) return
    val scale = minOf(viewWidth / videoWidth.toFloat(), viewHeight / videoHeight.toFloat())
    val contentWidth = videoWidth * scale
    val contentHeight = videoHeight * scale
    val matrix = Matrix()
    matrix.setScale(
        contentWidth / viewWidth,
        contentHeight / viewHeight,
        viewWidth / 2f,
        viewHeight / 2f
    )
    view.setTransform(matrix)
}

private fun formatVideoSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
