package com.nanu.chat.signalpoc.ui.signal.media

import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.nanu.chat.signalpoc.data.AttachmentFiles
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.data.AvatarStore
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * WhatsApp's full-screen photo viewer.
 *
 * A black canvas with a horizontal pager over every photo in the conversation
 * (swipe left/right, exactly like WhatsApp), the photo at fit scale,
 * double-tap-to-zoom, a gradient app bar carrying back + avatar + name + message
 * time + a page counter, and a gradient action bar (reply / star / info / delete
 * / save / share) that always acts on the photo on screen. Tapping the photo
 * toggles the chrome instead of closing the viewer.
 */
@Composable
fun WhatsAppMediaViewer(
    photos: List<ChatMessageEntity>,
    startIndex: Int,
    peerName: String,
    peerId: Long,
    avatarStore: AvatarStore,
    onDismiss: () -> Unit,
    onReply: (ChatMessageEntity) -> Unit,
    onStar: (ChatMessageEntity) -> Unit,
    onInfo: (ChatMessageEntity) -> Unit,
    onDelete: (ChatMessageEntity) -> Unit,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onMediaOpened: (ChatMessageEntity) -> Unit = {}
) {
    if (photos.isEmpty()) return

    val pager = rememberPagerState(
        initialPage = startIndex.coerceIn(0, photos.lastIndex),
        pageCount = { photos.size }
    )
    var currentMessage by remember { mutableStateOf(photos[pager.currentPage]) }

    // Track when user swipes to a new photo, so view-once can be marked opened.
    LaunchedEffect(pager.currentPage) {
        val msg = photos[pager.currentPage]
        if (msg.id != currentMessage.id) {
            currentMessage = msg
            onMediaOpened(msg)
        }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }

    // WhatsApp closes the viewer by dragging the photo down: the picture
    // follows the finger, the chrome fades with it, and letting go past a
    // threshold dismisses. Releasing earlier springs the photo back.
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var dragY by remember { mutableFloatStateOf(0f) }
    var viewportHeight by remember { mutableFloatStateOf(0f) }
    val dismissDistance = with(density) { 120.dp.toPx() }
    val dragProgress = (dragY / dismissDistance).coerceIn(0f, 1f)

    fun settleDrag() {
        if (dragY > dismissDistance) {
            val target = if (viewportHeight > 0f) viewportHeight else 2400f
            scope.launch {
                animate(dragY, target, animationSpec = tween(170)) { value, _ -> dragY = value }
                onDismiss()
            }
        } else {
            scope.launch {
                animate(dragY, 0f, animationSpec = tween(170)) { value, _ -> dragY = value }
            }
        }
    }

    // A one-time photo is shown once, with no reply/star/share affordances: the
    // same restriction WhatsApp applies so the picture cannot be forwarded.
    val currentViewOnce = remember(currentMessage.id, currentMessage.body) {
        AttachmentEnvelope.decode(currentMessage.body)?.viewOnce == true
    }

    val clock = remember(currentMessage.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(currentMessage.timestamp))
    }

    // WhatsApp keeps a photo's caption on the photo itself: the viewer draws it
    // over the bottom of the picture, so a one-time photo's caption disappears
    // with the picture instead of lingering in the chat.
    val currentCaption = remember(currentMessage.id, currentMessage.body) {
        AttachmentEnvelope.decode(currentMessage.body)?.caption.orEmpty().trim()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Force the dialog window to full screen. Without this the window wraps
        // its content, so a bottom-aligned action bar ends up mid-screen.
        val view = LocalView.current
        DisposableEffect(Unit) {
            val provider = view as? DialogWindowProvider
                ?: view.parent as? DialogWindowProvider
            provider?.window?.setLayout(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.MATCH_PARENT
            )
            onDispose { }
        }
        // View-once media must not be captured to screenshots or screen recordings.
        DisposableEffect(currentViewOnce) {
            val provider = view as? DialogWindowProvider
                ?: view.parent as? DialogWindowProvider
            val window = provider?.window
            if (currentViewOnce) {
                window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
            onDispose {
                if (currentViewOnce) {
                    window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { viewportHeight = it.height.toFloat() }
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .fillMaxSize()
                    // The whole photo follows the dismiss drag and fades out as
                    // it leaves, the way WhatsApp's viewer behaves.
                    .graphicsLayer {
                        translationY = dragY
                        val shrink = 1f - dragProgress * 0.12f
                        scaleX = shrink
                        scaleY = shrink
                        alpha = 1f - dragProgress * 0.5f
                    }
            ) { page ->
                val pageMessage = photos[page]
                val pageViewOnce = remember(pageMessage.id, pageMessage.body) {
                    AttachmentEnvelope.decode(pageMessage.body)?.viewOnce == true
                }
                ZoomablePhoto(
                    message = pageMessage,
                    loadAttachment = loadAttachment,
                    onTap = {
                        // A one-time photo is dismissed only with Back or the
                        // close button: a stray tap used to end the view before
                        // the user could zoom in on it.
                        if (!pageViewOnce) chromeVisible = !chromeVisible
                    },
                    onDragDown = { dy ->
                        // Downward movement tracks the finger; upward movement
                        // rubber-bands so the photo cannot be pulled off-screen.
                        dragY = if (dy < 0f) {
                            (dragY + dy * 0.35f)
                                .coerceAtLeast(-dismissDistance * 0.5f)
                        } else {
                            dragY + dy
                        }
                    },
                    onDragRelease = { settleDrag() }
                )
            }

            // --- Caption over the photo ------------------------------------
            if (currentCaption.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 1f - dragProgress }
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 40.dp,
                            bottom = if (currentViewOnce || !chromeVisible) 20.dp else 78.dp
                        )
                ) {
                    Text(
                        text = currentCaption,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White
                    )
                }
            }

            // --- Top app bar ------------------------------------------------
            if (chromeVisible && dragProgress < 0.98f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 1f - dragProgress }
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    UserAvatar(
                        userId = peerId,
                        name = peerName,
                        store = avatarStore,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = peerName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = clock,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1
                        )
                    }
                    if (currentViewOnce) {
                        // A one-time photo shows its "1" marker instead of a
                        // page counter and offers no menu of actions.
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "1",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    } else {
                        Text(
                            text = "${pager.currentPage + 1} / ${photos.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More options",
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Reply") },
                                    onClick = { menuOpen = false; onReply(currentMessage) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (currentMessage.starred) "Unstar" else "Star") },
                                    onClick = { menuOpen = false; onStar(currentMessage) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Message info") },
                                    onClick = { menuOpen = false; onInfo(currentMessage) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    onClick = { menuOpen = false; onDelete(currentMessage) }
                                )
                            }
                        }
                    }
                }
            }

            // --- Bottom action bar, pinned to the bottom -------------------
            if (!currentViewOnce && chromeVisible && dragProgress < 0.98f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 1f - dragProgress }
                        .background(Color.Black)
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerAction(Icons.AutoMirrored.Filled.Reply, "Reply") { onReply(currentMessage) }
                    ViewerAction(
                        if (currentMessage.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        if (currentMessage.starred) "Unstar" else "Star"
                    ) { onStar(currentMessage) }
                    ViewerAction(Icons.Filled.Info, "Message info") { onInfo(currentMessage) }
                    ViewerAction(Icons.Filled.Delete, "Delete") { onDelete(currentMessage) }
                    ShareOrSaveAction(currentMessage, loadAttachment)
                }
            }
        }
    }
}

/**
 * One pager page: loads the sealed attachment, shows it at fit scale, and
 * supports pinch-to-zoom, one-finger pan while zoomed, double-tap to jump
 * between fit and 2.5x, and a tap that toggles the chrome.
 *
 * The gesture loop deliberately consumes nothing while the photo sits at fit
 * scale with one finger down: otherwise every horizontal drag would be eaten
 * here and the [HorizontalPager] could never swipe to the next photo.
 */
@Composable
private fun ZoomablePhoto(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?,
    onTap: () -> Unit,
    onDragDown: (Float) -> Unit = {},
    onDragRelease: () -> Unit = {}
) {
    val path by produceState(initialValue = message.attachmentPath, message.id) {
        // A stale DB path must not block the download, so validate the file.
        value = AttachmentFiles.pathIfExists(message.attachmentPath) ?: loadAttachment(message)
    }
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        val local = path ?: return@produceState
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(local) }
    }

    val scope = rememberCoroutineScope()
    var scale by remember(message.id) { mutableFloatStateOf(1f) }
    var offset by remember(message.id) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    // Keeps the photo inside the window once it is larger than the viewport.
    fun clamp(value: Offset, current: Float): Offset {
        if (current <= 1.001f || boxSize.width == 0) return Offset.Zero
        val maxX = boxSize.width * (current - 1f) / 2f
        val maxY = boxSize.height * (current - 1f) / 2f
        return Offset(
            value.x.coerceIn(-maxX, maxX),
            value.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = if (scale > 1.001f) "Photo zoomed" else "Photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    // The parameter overload (not the block one) so every change
                    // to the zoom/pan state is guaranteed to be applied.
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                    // Zoom/pan first so it can consume drags, then taps.
                    .pointerInput(message.id) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            // One finger only pans once the photo is enlarged;
                            // a second finger always starts a pinch.
                            var zooming = scale > 1.001f
                            // Vertical movement at fit scale belongs to the
                            // "drag down to close" gesture, horizontal movement
                            // to the pager.
                            var verticalTravel = 0f
                            var draggingDown = false
                            val slop = viewConfiguration.touchSlop
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.count { it.pressed }
                                if (pressed == 0) break
                                if (pressed >= 2) zooming = true
                                val panChange = event.calculatePan()
                                val zoomChange = event.calculateZoom()
                                if (zooming) {
                                    if (zoomChange != 1f || panChange != Offset.Zero) {
                                        val next = (scale * zoomChange).coerceIn(1f, 6f)
                                        scale = next
                                        offset = clamp(offset + panChange, next)
                                    }
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                // The pager claiming the gesture (a horizontal
                                // swipe) wins; stop tracking vertical travel.
                                if (event.changes.any { it.isConsumed }) break
                                if (!draggingDown) {
                                    verticalTravel += panChange.y
                                    if (kotlin.math.abs(verticalTravel) > slop &&
                                        kotlin.math.abs(verticalTravel) >
                                        kotlin.math.abs(panChange.x) * 2
                                    ) {
                                        draggingDown = true
                                    }
                                }
                                if (draggingDown) {
                                    onDragDown(panChange.y)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            if (draggingDown) onDragRelease()
                        }
                    }
                    .pointerInput(message.id) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = { tap ->
                                scope.launch {
                                    if (scale > 1.05f) {
                                        animate(scale, 1f, animationSpec = tween(180)) { v, _ ->
                                            scale = v
                                        }
                                        offset = Offset.Zero
                                    } else {
                                        val target = 2.5f
                                        // Zoom toward the tapped point.
                                        val centre = Offset(
                                            boxSize.width / 2f,
                                            boxSize.height / 2f
                                        )
                                        val shift = (centre - tap) * (target - 1f)
                                        animate(scale, target, animationSpec = tween(180)) { v, _ ->
                                            scale = v
                                            offset = clamp(shift * (v - 1f) / (target - 1f), v)
                                        }
                                    }
                                }
                            }
                        )
                    }
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White,
                strokeWidth = 2.dp
            )
        }
    }
}

/** Save locally, then share the decrypted file, mirroring WhatsApp's actions. */
@Composable
private fun ShareOrSaveAction(
    message: ChatMessageEntity,
    loadAttachment: suspend (ChatMessageEntity) -> String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // No fillMaxSize wrapper here: it would stretch the whole action Row to full
    // height and center the icons vertically on the photo.
    ViewerAction(Icons.Filled.Share, "Share") {
        scope.launch {
            val local = AttachmentFiles.pathIfExists(message.attachmentPath)
                ?: loadAttachment(message)
            local?.let { path ->
                val file = File(path)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share"))
            }
        }
    }
}

/** A single icon button in the viewer's bottom bar. */
@Composable
private fun ViewerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
    }
}