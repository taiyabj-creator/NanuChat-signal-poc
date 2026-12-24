package com.nanu.chat.signalpoc.ui.screen

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.data.AttachmentFiles
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen

/**
 * Full-screen playback for a received or sent video. Regular clips fill the
 * screen with the standard video controls; round video notes play inside a
 * centred circle and loop, matching WhatsApp.
 */
@Composable
fun VideoPlaybackDialog(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onDismiss: () -> Unit
) {
    val meta = remember(message.body) { AttachmentEnvelope.decode(message.body) }
    val videoNote = meta?.videoNote == true
    var path by remember(message.id) {
        mutableStateOf(AttachmentFiles.pathIfExists(message.attachmentPath))
    }
    var player by remember { mutableStateOf<VideoView?>(null) }
    var videoRatio by remember { mutableFloatStateOf(1f) }
    var failed by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(message.id, message.attachmentPath) {
        val cached = AttachmentFiles.pathIfExists(message.attachmentPath)
        if (cached != null) {
            path = cached
            return@LaunchedEffect
        }
        val loaded = runCatching { loadAttachment(message) }.getOrNull()
        if (loaded != null) {
            path = loaded
        } else {
            failed = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        DisposableEffect(Unit) {
            onDispose { runCatching { player?.stopPlayback() } }
        }
        // View-once videos are protected from screenshots/screen capture too.
        val dialogView = LocalView.current
        DisposableEffect(meta?.viewOnce) {
            val provider = dialogView as? DialogWindowProvider
                ?: dialogView.parent as? DialogWindowProvider
            val window = provider?.window
            if (meta?.viewOnce == true) {
                window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
            onDispose {
                if (meta?.viewOnce == true) {
                    window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            val localPath = path
            val videoModifier = if (videoNote) {
                val side = 260.dp
                if (videoRatio >= 1f) {
                    Modifier.requiredSize(side * videoRatio, side)
                } else {
                    Modifier.requiredSize(side, side / videoRatio)
                }
            } else {
                Modifier.fillMaxSize()
            }
            if (localPath != null) {
                Box(
                    modifier = if (videoNote) {
                        Modifier
                            .align(Alignment.Center)
                            .size(260.dp)
                            .clip(CircleShape)
                    } else {
                        Modifier.fillMaxSize()
                    },
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                if (!videoNote) {
                                    setMediaController(MediaController(ctx).also {
                                        it.setAnchorView(this)
                                    })
                                }
                                if (localPath.startsWith("content://")) {
                                    setVideoURI(Uri.parse(localPath))
                                } else {
                                    setVideoPath(localPath)
                                }
                                setOnPreparedListener { mp ->
                                    val w = mp.videoWidth
                                    val h = mp.videoHeight
                                    if (w > 0 && h > 0) {
                                        videoRatio = w.toFloat() / h.toFloat()
                                    }
                                    if (videoNote) mp.isLooping = true
                                    start()
                                }
                                if (videoNote) {
                                    setOnCompletionListener { start() }
                                }
                                player = this
                            }
                        },
                        modifier = videoModifier,
                        update = { view ->
                            if (!videoNote && !view.isPlaying) {
                                // Keep the user's paused state; nothing to do.
                            }
                        }
                    )
                }
            } else if (failed) {
                Text(
                    text = "Could not open video",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                    fontSize = 15.sp
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close video",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
