package com.nanu.chat.signalpoc.ui.screen

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nanu.chat.signalpoc.ui.component.rememberWaHaptics
import com.nanu.chat.signalpoc.ui.theme.WaBrandGreen
import com.nanu.chat.signalpoc.ui.util.NanuImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * WhatsApp's in-app camera, rebuilt from the shipping Android client:
 *
 * - the live preview is framed at 16:9 between black status-bar and mode-bar
 *   bands, so it sits exactly where WhatsApp's does on a 360x780dp screen;
 * - a plain white close X top-left and a translucent 52dp flash circle
 *   top-right over the preview;
 * - the bottom cluster overlays the preview: a 72dp shutter with its white
 *   ring and 48dp core between a 60dp gallery button, a 60dp AR-effect button
 *   and a 60dp camera-switch button, above an edge-to-edge 72dp filmstrip;
 * - the black mode bar below the preview carries `Video`, the selected
 *   `Photo` pill, and `Video note`.
 */
/** The three capture modes in WhatsApp's bottom camera bar. */
private enum class CameraCaptureMode(val label: String) {
    Video("Video"),
    Photo("Photo"),
    VideoNote("Video note")
}

@Composable
fun WhatsAppCameraScreen(
    initialHd: Boolean,
    onClose: () -> Unit,
    onSend: (Uri, Boolean, String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val loader = remember(context) { NanuImageLoader.get(context) }
    val waHaptics = rememberWaHaptics()

    var hd by remember { mutableStateOf(initialHd) }
    // Remember the last camera the user chose; the first launch defaults to the
    // selfie camera like WhatsApp's camera, then respects a later switch.
    val cameraPrefs = remember(context) {
        context.getSharedPreferences("nanuchat_camera", Context.MODE_PRIVATE)
    }
    var flashOn by remember { mutableStateOf(false) }
    var lensFacing by remember {
        val saved = cameraPrefs.getInt(
            "lens_facing",
            CameraSelector.LENS_FACING_FRONT
        )
        mutableIntStateOf(
            if (saved == CameraSelector.LENS_FACING_FRONT ||
                saved == CameraSelector.LENS_FACING_BACK
            ) {
                saved
            } else {
                CameraSelector.LENS_FACING_FRONT
            }
        )
    }
    var captured by remember { mutableStateOf<File?>(null) }
    var capturedKind by remember { mutableStateOf(CameraActivity.KIND_PHOTO) }
    var captureMode by remember { mutableStateOf(CameraCaptureMode.Photo) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recordingNote by remember { mutableStateOf(false) }
    var discardRecording by remember { mutableStateOf(false) }
    var recordingStartedAt by remember { mutableLongStateOf(0L) }
    var recordingElapsedMs by remember { mutableLongStateOf(0L) }
    var recordingProgress by remember { mutableFloatStateOf(0f) }
    var pendingAudioStart by remember { mutableStateOf(false) }
    var galleryPick by remember { mutableStateOf<GalleryMedia?>(null) }
    var showGallery by remember { mutableStateOf(false) }
    var recentMedia by remember { mutableStateOf<List<GalleryMedia>>(emptyList()) }
    var allMedia by remember { mutableStateOf<List<GalleryMedia>>(emptyList()) }
    var stripExpanded by remember { mutableStateOf(false) }
    var stripDrag by remember { mutableFloatStateOf(0f) }
    var enabled by remember { mutableStateOf(hasCameraPermission(context)) }
    // The filmstrip reads the device gallery (photos and videos). Without the
    // grant MediaStore only returns this app's own media, which made the strip
    // look like "one old photo".
    var mediaGranted by remember { mutableStateOf(hasVisualMediaAccess(context)) }

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { mediaGranted = hasVisualMediaAccess(context) }

    LaunchedEffect(Unit) {
        if (!hasFullVisualMediaAccess(context)) {
            val missing = missingVisualMediaPermissions(context)
            if (missing.isNotEmpty()) mediaLauncher.launch(missing)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        enabled = granted
        if (!granted) onClose()
    }

    LaunchedEffect(Unit) {
        if (!enabled) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(mediaGranted) {
        if (mediaGranted) {
            val loaded = withContext(Dispatchers.IO) { loadGalleryMedia(context) }
            recentMedia = loaded
            allMedia = loaded
        } else {
            recentMedia = emptyList()
            allMedia = emptyList()
        }
    }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    /** Starts a CameraX recording into the cache; finalizes into [captured]. */
    fun startVideoRecording() {
        val vc = videoCapture ?: return
        if (recording) return
        val note = captureMode == CameraCaptureMode.VideoNote
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, (if (note) "note_" else "video_") + System.currentTimeMillis() + ".mp4")
        discardRecording = false
        recordingNote = note
        val options = FileOutputOptions.Builder(file).build()
        var pending = vc.output.prepareRecording(context, options)
        if (hasAudioPermission(context)) pending = pending.withAudioEnabled()
        val record = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    recording = true
                    recordingStartedAt = System.currentTimeMillis()
                    recordingElapsedMs = 0L
                    recordingProgress = 0f
                }

                is VideoRecordEvent.Finalize -> {
                    val wasDiscard = discardRecording
                    recording = false
                    activeRecording = null
                    discardRecording = false
                    when {
                        event.hasError() || wasDiscard -> {
                            file.delete()
                            if (!wasDiscard) {
                                Toast.makeText(
                                    context,
                                    "Recording failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }

                        file.exists() && file.length() > 0 -> {
                            capturedKind = if (note) {
                                CameraActivity.KIND_VIDEO_NOTE
                            } else {
                                CameraActivity.KIND_VIDEO
                            }
                            captured = file
                        }
                    }
                }
            }
        }
        activeRecording = record
    }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingAudioStart) {
            pendingAudioStart = false
            startVideoRecording()
        } else {
            pendingAudioStart = false
            if (!granted) {
                Toast.makeText(
                    context,
                    "Allow microphone access to record video",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Stop an in-flight recording when leaving the camera activity.
    val latestRecording by rememberUpdatedState(activeRecording)
    DisposableEffect(Unit) {
        onDispose { runCatching { latestRecording?.stop() } }
    }

    val maxRecordMs = 60_000L
    LaunchedEffect(recording) {
        while (recording) {
            delay(100)
            val elapsed = System.currentTimeMillis() - recordingStartedAt
            recordingElapsedMs = elapsed
            recordingProgress = (elapsed.toFloat() / maxRecordMs.toFloat()).coerceIn(0f, 1f)
            if (elapsed >= maxRecordMs) {
                activeRecording?.stop()
                break
            }
        }
    }

    DisposableEffect(lensFacing, enabled, flashOn, captureMode) {
        if (!enabled) return@DisposableEffect onDispose { }
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val requestedLens = lensFacing
                val otherLens = if (requestedLens == CameraSelector.LENS_FACING_FRONT) {
                    CameraSelector.LENS_FACING_BACK
                } else {
                    CameraSelector.LENS_FACING_FRONT
                }
                val requestedSelector =
                    CameraSelector.Builder().requireLensFacing(requestedLens).build()
                val otherSelector =
                    CameraSelector.Builder().requireLensFacing(otherLens).build()
                val selector = when {
                    provider.hasCamera(requestedSelector) -> requestedSelector
                    provider.hasCamera(otherSelector) -> {
                        // Device has no camera on the requested side: bind the
                        // other one and remember it so the switch icon matches.
                        cameraPrefs.edit().putInt("lens_facing", otherLens).apply()
                        lensFacing = otherLens
                        otherSelector
                    }
                    else -> requestedSelector
                }
                provider.unbindAll()
                if (captureMode == CameraCaptureMode.Photo) {
                    videoCapture = null
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageCapture
                    )
                    imageCapture.flashMode =
                        if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                } else {
                    val note = captureMode == CameraCaptureMode.VideoNote
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                if (note) Quality.SD else Quality.HD,
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                            )
                        )
                        // Keep clips comfortably under the 50 MB attachment cap
                        // (60 s max at 3 Mbps is ~22 MB).
                        .setTargetVideoEncodingBitRate(
                            if (note) 1_500_000 else 3_000_000
                        )
                        .build()
                    val vc = VideoCapture.withOutput(recorder)
                    videoCapture = vc
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        vc
                    )
                    runCatching {
                        camera.cameraControl.enableTorch(
                            flashOn && requestedLens == CameraSelector.LENS_FACING_BACK
                        )
                    }
                }
            }
        }, executor)
        onDispose {
            runCatching { activeRecording?.stop() }
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    val videoMode = captureMode != CameraCaptureMode.Photo

    val capture: () -> Unit = {
        waHaptics.key()
        when {
            captureMode == CameraCaptureMode.Photo -> {
                val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                val file = File(dir, "shot_${System.currentTimeMillis()}.jpg")
                val options = ImageCapture.OutputFileOptions.Builder(file).build()
                imageCapture.takePicture(
                    options,
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            capturedKind = CameraActivity.KIND_PHOTO
                            captured = file
                        }

                        override fun onError(exception: ImageCaptureException) {
                            android.widget.Toast
                                .makeText(
                                    context,
                                    "Could not take the photo",
                                    android.widget.Toast.LENGTH_SHORT
                                )
                                .show()
                        }
                    }
                )
            }

            recording -> {
                activeRecording?.stop()
            }

            !enabled -> {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }

            else -> {
                if (hasAudioPermission(context)) {
                    startVideoRecording()
                } else {
                    pendingAudioStart = true
                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    val selectMode: (CameraCaptureMode) -> Unit = { next ->
        if (!recording && captureMode != next) {
            waHaptics.tick()
            captureMode = next
        }
    }

    // Runs inside CameraActivity, whose window is a true full-screen surface
    // (0..display height, status bar hidden) like WhatsApp's camera activity.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
            val pendingFile = captured
            val pendingPick = galleryPick

            if (pendingFile != null || pendingPick != null) {
                // Photo/video captured or picked - return the URI back to
                // ChatScreen, which opens the editor for photos or the review
                // sheet for videos, exactly like WhatsApp's camera roll.
                val uri = pendingFile?.let { Uri.fromFile(it) } ?: pendingPick!!.uri
                val kind = when {
                    pendingFile != null -> capturedKind
                    pendingPick?.isVideo == true -> CameraActivity.KIND_VIDEO
                    else -> CameraActivity.KIND_PHOTO
                }
                onSend(uri, hd, kind)
                captured = null
                galleryPick = null
                return@Box
            }

            // WhatsApp frames the live preview at 16:9 and centres it between
            // the black status-bar strip and the black mode bar.
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-1).dp)
                    .fillMaxWidth()
                    .aspectRatio(9f / 16f)
            ) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                if (!enabled) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Allow camera access to take photos",
                            color = Color.White,
                            fontSize = 15.sp
                        )
                    }
                }

                // Top-left: plain white close X (no background circle).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 6.dp)
                        .size(52.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (recording) {
                                discardRecording = true
                                activeRecording?.stop()
                            }
                            onClose()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close camera",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Top-right: 52dp translucent flash circle.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 6.dp)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(enabled = !recording) { flashOn = !flashOn },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = if (flashOn) "Turn flash off" else "Turn flash on",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Round video-note framing: darken everything outside the
                // central circle while recording/aiming a video note.
                if (captureMode == CameraCaptureMode.VideoNote) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = size.minDimension * 0.36f
                        val hole = Rect(
                            center.x - radius,
                            center.y - radius,
                            center.x + radius,
                            center.y + radius
                        )
                        if (!recording) {
                            val shade = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(Rect(0f, 0f, size.width, size.height))
                                addOval(hole)
                            }
                            drawPath(shade, Color.Black.copy(alpha = 0.55f))
                        }
                        drawCircle(
                            color = Color.White.copy(alpha = if (recording) 0.75f else 0.55f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        if (recording) {
                            drawArc(
                                color = Color(0xFFFF3B30),
                                startAngle = -90f,
                                sweepAngle = 360f * recordingProgress.coerceIn(0f, 1f),
                                useCenter = false,
                                topLeft = Offset(center.x - radius, center.y - radius),
                                size = Size(radius * 2f, radius * 2f),
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            )
                        }
                    }
                }

                // Recording timer pill at the top of the preview.
                if (recording) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF3B30))
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = formatRecordingDuration(recordingElapsedMs),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Bottom cluster, measured from WhatsApp top to bottom:
                // edge-to-edge 72dp filmstrip, 8dp gap, 72dp control row, then
                // 16dp breathing room above the preview's bottom edge.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    // Edge-to-edge filmstrip: 72dp squares with 4dp gaps. A
                    // small handle above it expands the strip upward into a
                    // scrollable grid of every recent photo and video, matching
                    // WhatsApp's camera-roll reveal.
                    if (recentMedia.isNotEmpty()) {
                        if (stripExpanded) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(4),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .height(232.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(allMedia, key = { it.uri.toString() }) { item ->
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(2.dp))
                                            .clickable { galleryPick = item }
                                    ) {
                                        GalleryThumb(
                                            media = item,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            GalleryVideoBadge(
                                                durationMs = item.durationMs,
                                                fontSize = 9,
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .clickable { stripExpanded = !stripExpanded }
                                .pointerInput(stripExpanded) {
                                    detectVerticalDragGestures(
                                        onDragEnd = {
                                            if (stripDrag < -18f && !stripExpanded) stripExpanded = true
                                            if (stripDrag > 18f && stripExpanded) stripExpanded = false
                                            stripDrag = 0f
                                        },
                                        onDragCancel = { stripDrag = 0f },
                                        onVerticalDrag = { change, amount ->
                                            change.consume()
                                            stripDrag += amount
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 32.dp, height = 18.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (stripExpanded) {
                                        Icons.Filled.KeyboardArrowDown
                                    } else {
                                        Icons.Filled.KeyboardArrowUp
                                    },
                                    contentDescription = if (stripExpanded) {
                                        "Collapse recent media"
                                    } else {
                                        "Expand recent media"
                                    },
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (!stripExpanded) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp),
                                contentPadding = PaddingValues(horizontal = 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(recentMedia, key = { it.uri.toString() }) { item ->
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .clickable { galleryPick = item }
                                    ) {
                                        GalleryThumb(
                                            media = item,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            GalleryVideoBadge(
                                                durationMs = item.durationMs,
                                                fontSize = 9,
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(72.dp))
                    }

                    Spacer(Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    ) {
                        CameraCircleButton(
                            onClick = { if (!recording) showGallery = true },
                            enabled = !recording,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Image,
                                contentDescription = "Gallery",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        CameraCircleButton(
                            onClick = { },
                            enabled = !recording,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 76.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoFixHigh,
                                contentDescription = "AR effect",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        ShutterButton(
                            onClick = capture,
                            videoMode = videoMode,
                            recording = recording,
                            progress = recordingProgress,
                            modifier = Modifier.align(Alignment.Center)
                        )

                        CameraCircleButton(
                            onClick = {
                                if (!recording) {
                                    val next = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                        CameraSelector.LENS_FACING_FRONT
                                    } else {
                                        CameraSelector.LENS_FACING_BACK
                                    }
                                    lensFacing = next
                                    cameraPrefs.edit().putInt("lens_facing", next).apply()
                                }
                            },
                            enabled = !recording,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cameraswitch,
                                contentDescription = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                    "Switch to front camera"
                                } else {
                                    "Switch to back camera"
                                },
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            // Bottom black mode bar: Video / Photo / Video note, with a pill
            // marking the active capture mode.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 72.dp, bottom = 0.7.dp)
                    .height(35.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CameraModeTab(
                    label = CameraCaptureMode.Video.label,
                    selected = captureMode == CameraCaptureMode.Video,
                    enabled = !recording,
                    onClick = { selectMode(CameraCaptureMode.Video) }
                )
                CameraModeTab(
                    label = CameraCaptureMode.Photo.label,
                    selected = captureMode == CameraCaptureMode.Photo,
                    enabled = !recording,
                    onClick = { selectMode(CameraCaptureMode.Photo) }
                )
                CameraModeTab(
                    label = CameraCaptureMode.VideoNote.label,
                    selected = captureMode == CameraCaptureMode.VideoNote,
                    enabled = !recording,
                    onClick = { selectMode(CameraCaptureMode.VideoNote) }
                )
            }

            // WhatsApp's full gallery: the gallery circle opens every photo and
            // video on the device as a grid; picking one returns it to the
            // editor (photo) or pre-send review (video).
            if (showGallery) {
                AllMediaGallery(
                    media = allMedia,
                    granted = mediaGranted,
                    hd = hd,
                    loader = loader,
                    onToggleHd = { hd = !hd },
                    onClose = { showGallery = false },
                    onRequestAccess = {
                        mediaLauncher.launch(
                            missingVisualMediaPermissions(context)
                                .ifEmpty { visualMediaPermissions() }
                        )
                    },
                    onPick = { item ->
                        showGallery = false
                        galleryPick = item
                    }
                )
            }
        }
}

/**
 * Full-screen "All media" gallery behind the camera's gallery button. Mirrors
 * WhatsApp: dark surface, close button, a "Recents ▾" title that opens the
 * shared folder sheet, a tappable HD chip and a 4-column grid of every photo
 * and video in the selected folder.
 */
@Composable
private fun AllMediaGallery(
    media: List<GalleryMedia>,
    granted: Boolean,
    hd: Boolean,
    loader: coil.ImageLoader,
    onToggleHd: () -> Unit,
    onClose: () -> Unit,
    onRequestAccess: () -> Unit,
    onPick: (GalleryMedia) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFolderId by remember { mutableStateOf("recents") }
    var folderMenuOpen by remember { mutableStateOf(false) }
    val folders = remember(media) { buildGalleryFolders(media) }
    val currentFolder = folders.firstOrNull { it.id == selectedFolderId } ?: folders.firstOrNull()
    val visibleMedia = currentFolder?.items.orEmpty()

    val systemPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val item = withContext(Dispatchers.IO) { galleryMediaFromUri(context, uri) }
                onPick(item)
            }
        }
    }
    val openSystemPicker: () -> Unit = {
        folderMenuOpen = false
        runCatching {
            systemPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        }.onFailure {
            Toast.makeText(context, "No system photo picker available", Toast.LENGTH_SHORT).show()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B141A))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 4.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Icon(Icons.Filled.Close, "Close", tint = Color.White)
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { folderMenuOpen = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = currentFolder?.name ?: "Recents",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Select folder",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                ) {
                    GalleryHdChip(
                        hd = hd,
                        textColor = Color.White,
                        onToggle = onToggleHd
                    )
                }
            }

            when {
                !granted -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Allow gallery access to see your photos",
                                color = Color.White,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(
                                text = "Allow gallery access",
                                color = WaBrandGreen,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(onClick = onRequestAccess)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                visibleMedia.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No photos or videos found", color = Color.White.copy(alpha = 0.7f))
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(0.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visibleMedia, key = { it.uri.toString() }) { item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable { onPick(item) }
                            ) {
                                GalleryThumb(
                                    media = item,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.isVideo) {
                                    GalleryVideoBadge(
                                        durationMs = item.durationMs,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (folderMenuOpen) {
            GalleryFolderSheet(
                folders = folders,
                currentFolder = currentFolder,
                dark = true,
                textColor = Color.White,
                fieldColor = Color(0xFF1F2C33),
                hd = hd,
                onToggleHd = onToggleHd,
                onClose = { folderMenuOpen = false },
                onSelectFolder = { folder ->
                    if (folder.isSystemPicker) {
                        openSystemPicker()
                    } else {
                        selectedFolderId = folder.id
                        folderMenuOpen = false
                    }
                }
            )
        }
    }
}

/**
 * 72dp shutter: 68dp white ring around a 48dp core. In Video and Video note
 * modes the core is the red record button; while recording it turns into a
 * red stop square and the ring draws the elapsed-time arc.
 */
@Composable
private fun ShutterButton(
    onClick: () -> Unit,
    videoMode: Boolean,
    recording: Boolean,
    progress: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(72.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(68.dp)) {
            val stroke = 3.5.dp.toPx()
            val radius = (size.minDimension - stroke) / 2f
            drawCircle(
                color = Color.White,
                radius = radius,
                style = Stroke(width = stroke)
            )
            if (recording) {
                val arcStroke = 4.dp.toPx()
                drawArc(
                    color = Color(0xFFFF3B30),
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(arcStroke / 2f, arcStroke / 2f),
                    size = Size(
                        size.width - arcStroke,
                        size.height - arcStroke
                    ),
                    style = Stroke(width = arcStroke, cap = StrokeCap.Round)
                )
            }
        }
        if (videoMode) {
            if (recording) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFFFF3B30))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30))
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/** 60dp tap target holding WhatsApp's 52dp translucent circle button. */
@Composable
private fun CameraCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(60.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = if (enabled) 0.45f else 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

/** One mode label in the bottom camera bar; the selected one gets the pill. */
@Composable
private fun CameraModeTab(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .height(35.dp)
            .widthIn(min = 72.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    selected -> Color(0xFF1A1A1A)
                    else -> Color.Transparent
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = if (enabled || selected) 1f else 0.5f),
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

private fun formatRecordingDuration(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(Locale.US, minutes, seconds)
}

private fun hasAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
