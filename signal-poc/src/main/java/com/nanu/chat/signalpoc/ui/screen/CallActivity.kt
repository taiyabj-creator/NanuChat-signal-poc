package com.nanu.chat.signalpoc.ui.screen

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.NanuChatApp
import com.nanu.chat.signalpoc.call.AudioOutput
import com.nanu.chat.signalpoc.call.CallManager
import com.nanu.chat.signalpoc.call.CallPhase
import com.nanu.chat.signalpoc.call.CallUiState
import com.nanu.chat.signalpoc.ui.component.UserAvatar
import com.nanu.chat.signalpoc.ui.component.rememberWaHaptics
import com.nanu.chat.signalpoc.ui.theme.NanuChatTheme
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

/**
 * Full-screen WhatsApp 2.26 style voice/video call screen. The actual peer
 * connection lives in [CallManager] so rotating or leaving the screen does not
 * drop the call. Colours follow the app's persisted light/dark theme.
 */
class CallActivity : FragmentActivity() {

    companion object {
        const val ACTION_SHOW_CALL = "com.nanu.chat.signalpoc.call.action.SHOW_CALL"
        const val ACTION_ANSWER_CALL = "com.nanu.chat.signalpoc.call.action.ANSWER_CALL"
        const val ACTION_DECLINE_CALL = "com.nanu.chat.signalpoc.call.action.DECLINE_CALL"
    }

    private val container get() = (application as NanuChatApp).container

    /** Whether the pending answer should start the local camera. */
    private var pendingAnswerCameraOn = true

    private val inPipState = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val manager = container.callManager
        val audioGranted = hasPermission(Manifest.permission.RECORD_AUDIO) ||
            result[Manifest.permission.RECORD_AUDIO] == true
        val cameraGranted = hasPermission(Manifest.permission.CAMERA) ||
            result[Manifest.permission.CAMERA] == true
        val state = manager.callState.value
        val needsCamera = state?.video == true && pendingAnswerCameraOn
        if (audioGranted && (!needsCamera || cameraGranted)) {
            manager.acceptIncoming(pendingAnswerCameraOn)
        } else {
            manager.declineIncoming("permission_denied")
        }
    }

    private val upgradeCameraLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) container.callManager.acceptVideoUpgrade()
        else container.callManager.declineVideoUpgrade()
    }

    /**
     * Android 12+ gates Bluetooth headset routing behind the runtime
     * BLUETOOTH_CONNECT permission. A denial must never block the call itself.
     */
    private val bluetoothPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        container.callManager.refreshAudioRoute()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureWindow()
        setContent {
            val container = this.container
            val themeMode by container.themeMode.collectAsStateWithLifecycle()
            val callState by container.callManager.callState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = when (themeMode) {
                ThemeMode.System -> systemDark
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val videoSurface = callState?.video == true
            val lightIcons = dark || videoSurface
            // Keep the display awake for the whole call (ringing, active voice
            // and especially video) instead of letting the system screen
            // timeout blank it mid-call. Clear it as soon as the call ends.
            LaunchedEffect(callState != null) {
                if (callState != null) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            LaunchedEffect(dark, videoSurface) {
                window.setBackgroundDrawable(
                    ColorDrawable(if (dark) 0xFF0B141A.toInt() else 0xFFF7F8FA.toInt())
                )
                enableEdgeToEdge(
                    statusBarStyle = if (lightIcons) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (lightIcons) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }
            NanuChatTheme(darkTheme = dark) {
                val palette = remember(dark) { callPalette(dark) }
                CallScreen(
                    manager = container.callManager,
                    palette = palette,
                    inPip = inPipState.value,
                    onRequestAnswer = { state, cameraOn -> handleAnswerRequest(state, cameraOn) },
                    onAcceptUpgrade = {
                        if (hasPermission(Manifest.permission.CAMERA)) {
                            container.callManager.acceptVideoUpgrade()
                        } else {
                            upgradeCameraLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    onDeclineUpgrade = { container.callManager.declineVideoUpgrade() },
                    onMinimise = { if (!enterCallPip()) finish() },
                    onCloseScreen = { finish() }
                )
            }
        }
        container.callManager.restorePendingIncomingIfNeeded()
        handleIntent(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            runCatching {
                bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        container.callManager.restorePendingIncomingIfNeeded()
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (container.callManager.callState.value?.phase == CallPhase.INCOMING) {
            container.callManager.clearIncomingNotification()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = container.callManager.callState.value
        if (state != null && state.phase != CallPhase.INCOMING) {
            enterCallPip()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipState.value = isInPictureInPictureMode
    }

    /**
     * Enters Android Picture-in-Picture so the active call stays visible and
     * tapping the small window returns straight to the call screen.
     */
    private fun enterCallPip(): Boolean {
        val state = container.callManager.callState.value
        if (state == null || state.phase == CallPhase.INCOMING) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (isInPictureInPictureMode) return true
        return runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(9, 16))
                .build()
            enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    private fun configureWindow() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        // Calls keep the screen on; the Compose effect toggles this off when
        // the call state is cleared, and onDestroy always removes it.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
    }

    private fun handleIntent(intent: Intent?) {
        val manager = container.callManager
        when (intent?.action) {
            ACTION_DECLINE_CALL -> {
                manager.declineIncoming()
                finish()
            }
            ACTION_ANSWER_CALL -> {
                val state = manager.callState.value
                if (state != null && state.phase == CallPhase.INCOMING) {
                    handleAnswerRequest(state, cameraOn = true)
                }
            }
        }
    }

    private fun handleAnswerRequest(state: CallUiState, cameraOn: Boolean) {
        pendingAnswerCameraOn = cameraOn
        val needed = buildList {
            if (!hasPermission(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (state.video && cameraOn && !hasPermission(Manifest.permission.CAMERA)) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (needed.isEmpty()) {
            container.callManager.acceptIncoming(cameraOn)
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}

// ---------------------------------------------------------------------------
// Theme palette (WhatsApp call screen tokens, light + dark)
// ---------------------------------------------------------------------------

private data class CallPalette(
    val dark: Boolean,
    val background: ComposeColor,
    val card: ComposeColor,
    val cardBorder: ComposeColor,
    val tonal: ComposeColor,
    val selected: ComposeColor,
    val onSelected: ComposeColor,
    val textPrimary: ComposeColor,
    val textSecondary: ComposeColor,
    val green: ComposeColor,
    val onGreen: ComposeColor,
    val red: ComposeColor,
    val onRed: ComposeColor,
    val redIcon: ComposeColor,
    val sheet: ComposeColor
)

private fun callPalette(dark: Boolean): CallPalette = if (dark) {
    CallPalette(
        dark = true,
        background = ComposeColor(0xFF0B141A),
        card = ComposeColor(0xFF12181C),
        cardBorder = ComposeColor(0x1AFFFFFF),
        tonal = ComposeColor(0xFF20272B),
        selected = ComposeColor(0xFFF7F8FA),
        onSelected = ComposeColor(0xFF0B141A),
        textPrimary = ComposeColor(0xFFFFFFFF),
        textSecondary = ComposeColor(0xFF8D9599),
        green = ComposeColor(0xFF1DAA61),
        onGreen = ComposeColor.White,
        red = ComposeColor(0xFFEA0038),
        onRed = ComposeColor.White,
        redIcon = ComposeColor(0xFFEA0038),
        sheet = ComposeColor(0xFF12181C)
    )
} else {
    CallPalette(
        dark = false,
        background = ComposeColor(0xFFF7F8FA),
        card = ComposeColor.White,
        cardBorder = ComposeColor(0xFFEAEDEE),
        tonal = ComposeColor(0xFFEEF1F2),
        selected = ComposeColor(0xFF111B21),
        onSelected = ComposeColor.White,
        textPrimary = ComposeColor(0xFF111B21),
        textSecondary = ComposeColor(0xFF667781),
        green = ComposeColor(0xFF1DAA61),
        onGreen = ComposeColor.White,
        red = ComposeColor(0xFFEA0038),
        onRed = ComposeColor.White,
        redIcon = ComposeColor(0xFFEA0038),
        sheet = ComposeColor.White
    )
}

private val CallCardShape = RoundedCornerShape(48.dp)
private val WhiteScrimShadow = Shadow(
    color = ComposeColor(0x4D000000),
    offset = Offset(0f, 4f),
    blurRadius = 4f
)

// ---------------------------------------------------------------------------
// Root
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CallScreen(
    manager: CallManager,
    palette: CallPalette,
    inPip: Boolean,
    onRequestAnswer: (CallUiState, Boolean) -> Unit,
    onAcceptUpgrade: () -> Unit,
    onDeclineUpgrade: () -> Unit,
    onMinimise: () -> Unit,
    onCloseScreen: () -> Unit
) {
    val state by manager.callState.collectAsStateWithLifecycle()

    if (state == null) {
        LaunchedEffect(Unit) { onCloseScreen() }
        Box(Modifier.fillMaxSize().background(palette.background))
        return
    }
    val s = state!!
    if (s.incomingUpgradeRequest) {
        AlertDialog(
            onDismissRequest = onDeclineUpgrade,
            title = { Text("Switch to video call?") },
            text = { Text("${s.peerName} wants to switch to a video call.") },
            confirmButton = {
                TextButton(onClick = onAcceptUpgrade) { Text("Accept") }
            },
            dismissButton = {
                TextButton(onClick = onDeclineUpgrade) { Text("Decline") }
            },
            containerColor = palette.sheet,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary
        )
    }
    if (inPip) {
        PipCallContent(manager = manager, palette = palette, state = s)
        return
    }
    val haptic = rememberWaHaptics()
    val context = LocalContext.current
    var showMore by remember { mutableStateOf(false) }
    var showAudioOutputs by remember { mutableStateOf(false) }
    var localFullScreen by remember { mutableStateOf(false) }
    var videoChromeVisible by remember(s.callId) { mutableStateOf(true) }
    var selfControlsVisible by remember(s.callId) { mutableStateOf(false) }
    var selfControlsTick by remember(s.callId) { mutableStateOf(0) }
    val selfScale by animateFloatAsState(
        targetValue = if (selfControlsVisible) 1.12f else 1f,
        label = "selfViewScale"
    )
    LaunchedEffect(selfControlsVisible, selfControlsTick) {
        if (selfControlsVisible) {
            delay(2600)
            selfControlsVisible = false
        }
    }

    val activeStyle = s.phase == CallPhase.ACTIVE || s.phase == CallPhase.CONNECTING
    val remoteVideoVisible = s.video && activeStyle
    val outgoingVideoVisible = s.video && s.videoEnabled && s.phase == CallPhase.OUTGOING
    val localFull = remoteVideoVisible && localFullScreen && s.videoEnabled
    val anyVideoLayer = remoteVideoVisible || outgoingVideoVisible
    val videoChromeVisibleNow = !(s.video && activeStyle) || videoChromeVisible

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (anyVideoLayer) ComposeColor(0xFF0B141A) else palette.background)
    ) {
        val density = LocalDensity.current
        val pipWidthPx = with(density) { 112.dp.toPx() }
        val pipHeightPx = with(density) { 156.dp.toPx() }
        val pipDefault = remember {
            Offset(
                (constraints.maxWidth - pipWidthPx - with(density) { 14.dp.toPx() })
                    .coerceAtLeast(0f),
                (constraints.maxHeight - pipHeightPx - with(density) { 104.dp.toPx() })
                    .coerceAtLeast(0f)
            )
        }
        val pipPosition = remember { mutableStateOf<Offset?>(null) }
        val pipUserDragged = remember { mutableStateOf(false) }
        val clampPip: (Offset) -> Offset = { p ->
            Offset(
                p.x.coerceIn(0f, (constraints.maxWidth - pipWidthPx).coerceAtLeast(0f)),
                p.y.coerceIn(0f, (constraints.maxHeight - pipHeightPx).coerceAtLeast(0f))
            )
        }
        val currentPipPos = pipPosition.value ?: pipDefault
        LaunchedEffect(constraints.maxWidth, constraints.maxHeight) {
            pipPosition.value = if (!pipUserDragged.value) {
                pipDefault
            } else {
                clampPip(pipPosition.value ?: pipDefault)
            }
        }

        if (remoteVideoVisible && localFull) {
            LocalVideoPreview(
                manager = manager,
                mirror = s.frontCamera,
                modifier = Modifier.fillMaxSize()
            )
        } else if (remoteVideoVisible) {
            RemoteVideo(manager = manager, modifier = Modifier.fillMaxSize())
        } else if (outgoingVideoVisible) {
            LocalVideoPreview(
                manager = manager,
                mirror = s.frontCamera,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (anyVideoLayer && videoChromeVisibleNow) {
            // WhatsApp's top readability scrim over live camera video.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                ComposeColor(0x80000000),
                                ComposeColor(0x33000000),
                                ComposeColor.Transparent
                            )
                        )
                    )
            )
            if (outgoingVideoVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    ComposeColor.Transparent,
                                    ComposeColor(0x66000000),
                                    ComposeColor(0xCC000000)
                                )
                            )
                        )
                )
            }
        }

        // Single tap on the live video toggles the call chrome (menus/controls).
        // The self-view stays on screen regardless of the chrome state.
        if (s.video && activeStyle) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(s.callId) {
                        detectTapGestures {
                            videoChromeVisible = !videoChromeVisible
                            selfControlsVisible = false
                        }
                    }
            )
        }

        if (s.phase == CallPhase.INCOMING) {
            IncomingContent(
                state = s,
                palette = palette,
                onDecline = { haptic.key(); manager.declineIncoming() },
                onAnswer = { cameraOn ->
                    haptic.key()
                    onRequestAnswer(s, cameraOn)
                },
                onMessage = onCloseScreen
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                if (videoChromeVisibleNow) {
                    CallHeader(
                        state = s,
                        palette = palette,
                        overVideo = anyVideoLayer,
                        onMinimise = { haptic.key(); onMinimise() },
                        onMessage = { haptic.key(); onMinimise() }
                    )
                }

                when (s.phase) {
                    CallPhase.OUTGOING -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!s.video) {
                                Box(
                                    modifier = Modifier.offset(y = 38.dp)
                                ) {
                                    CallAvatar(state = s, size = 200.dp, palette = palette)
                                }
                            }
                        }
                        if (s.video) {
                            if (videoChromeVisibleNow) {
                                OutgoingVideoControls(
                                    state = s,
                                    onAudio = { haptic.key(); showAudioOutputs = true },
                                    onVideo = { haptic.key(); manager.toggleVideo() },
                                    onMute = { haptic.key(); manager.toggleMute() },
                                    onEnd = { haptic.key(); manager.hangup() }
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                        } else {
                            EndCallBar(
                                overVideo = outgoingVideoVisible,
                                palette = palette,
                                label = "End",
                                contentDescription = "End call",
                                onClick = { haptic.key(); manager.hangup() }
                            )
                        }
                    }

                    CallPhase.CONNECTING, CallPhase.ACTIVE -> {
                        if (!s.video) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(modifier = Modifier.offset(y = 38.dp)) {
                                    CallAvatar(state = s, size = 200.dp, palette = palette)
                                }
                            }
                            ActiveControls(
                                state = s,
                                palette = palette,
                                onAudio = { haptic.key(); showAudioOutputs = true },
                                onVideo = { haptic.key(); manager.upgradeToVideo() },
                                onMute = { haptic.key(); manager.toggleMute() },
                                onMore = { haptic.key(); showMore = true },
                                onShare = {
                                    haptic.key()
                                    Toast.makeText(
                                        context,
                                        "Switch to video call to share your screen.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onEnd = { haptic.key(); manager.hangup() }
                            )
                            Spacer(Modifier.height(16.dp))
                        } else {
                            // WhatsApp's active video call keeps the remote video
                            // full-screen and floats five icon-only controls over it.
                            Spacer(Modifier.weight(1f))
                            if (videoChromeVisibleNow) {
                                VideoActiveControls(
                                    state = s,
                                    onAudio = { haptic.key(); showAudioOutputs = true },
                                    onVideo = { haptic.key(); manager.toggleVideo() },
                                    onMute = { haptic.key(); manager.toggleMute() },
                                    onMore = { haptic.key(); showMore = true },
                                    onEnd = { haptic.key(); manager.hangup() }
                                )
                            }
                        }
                    }

                    CallPhase.INCOMING -> Unit
                }
            }
        }

        // WhatsApp-style stacked circular actions on the right. Shown while
        // calling (voice/video) and over the active video call; collapses with
        // a background tap like the rest of the chrome.
        if (videoChromeVisibleNow && s.phase != CallPhase.INCOMING &&
            (s.phase == CallPhase.OUTGOING || (s.video && activeStyle))
        ) {
            CallSideActions(
                state = s,
                palette = palette,
                overVideo = anyVideoLayer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 74.dp, end = 12.dp),
                onFlipCamera = { haptic.key(); manager.switchCamera() },
                onAudio = { haptic.key(); showAudioOutputs = true },
                onMore = { haptic.key(); showMore = true }
            )
        }

        // Draggable self-view. Single tap enlarges it briefly and reveals the
        // flip-camera control; double-tap swaps it with the remote view. It
        // must stay visible even when the surrounding controls are hidden.
        if (s.video && activeStyle) {
            val pipShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            currentPipPos.x.roundToInt(),
                            currentPipPos.y.roundToInt()
                        )
                    }
                    .width(112.dp)
                    .height(156.dp)
                    .graphicsLayer {
                        scaleX = selfScale
                        scaleY = selfScale
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
                    .clip(pipShape)
                    .background(ComposeColor(0xFF20272B))
                    .border(1.dp, ComposeColor(0x33FFFFFF), pipShape)
                    .semantics {
                        contentDescription = if (localFull) {
                            "Show remote video"
                        } else {
                            "Show my video"
                        }
                    }
                    .pointerInput(constraints.maxWidth, constraints.maxHeight) {
                        var startLocal: Offset? = null
                        detectDragGestures(
                            onDragStart = { pos ->
                                startLocal = pos
                                selfControlsVisible = false
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val start = startLocal
                                if (start != null) {
                                    val current = pipPosition.value ?: pipDefault
                                    pipUserDragged.value = true
                                    pipPosition.value = clampPip(
                                        current + (change.position - start)
                                    )
                                }
                            },
                            onDragEnd = { startLocal = null },
                            onDragCancel = { startLocal = null }
                        )
                    }
                    .pointerInput(s.videoEnabled, localFull) {
                        detectTapGestures(
                            onTap = {
                                if (localFull) {
                                    localFullScreen = false
                                    selfControlsVisible = false
                                } else if (s.videoEnabled) {
                                    selfControlsVisible = !selfControlsVisible
                                    if (selfControlsVisible) selfControlsTick++
                                }
                            },
                            onDoubleTap = {
                                if (s.videoEnabled) {
                                    localFullScreen = !localFullScreen
                                    selfControlsVisible = false
                                }
                            }
                        )
                    }
            ) {
                if (localFull) {
                    RemoteVideo(manager = manager, modifier = Modifier.fillMaxSize())
                } else {
                    LocalCameraPiP(
                        manager = manager,
                        state = s,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (selfControlsVisible && s.videoEnabled) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(ComposeColor(0x99000000))
                                .semantics { contentDescription = "Flip camera" }
                                .clickable(role = Role.Button) {
                                    haptic.key()
                                    manager.switchCamera()
                                    selfControlsTick++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cameraswitch,
                                contentDescription = null,
                                tint = ComposeColor.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showMore) {
            ModalBottomSheet(
                onDismissRequest = { showMore = false },
                containerColor = palette.sheet,
                contentColor = palette.textPrimary,
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
                ) {
                    SheetRow(
                        icon = Icons.Filled.Chat,
                        label = "Message",
                        tint = palette.textPrimary,
                        onClick = {
                            showMore = false
                            onMinimise()
                        }
                    )
                    SheetRow(
                        icon = audioOutputIcon(s.audioRoute),
                        label = "Audio output",
                        tint = palette.textPrimary,
                        onClick = {
                            showMore = false
                            showAudioOutputs = true
                        }
                    )
                    SheetRow(
                        icon = Icons.Filled.KeyboardArrowDown,
                        label = "Minimise call",
                        tint = palette.textPrimary,
                        onClick = {
                            showMore = false
                            onMinimise()
                        }
                    )
                }
            }
        }

        if (showAudioOutputs) {
            AudioOutputSheet(
                routes = s.availableAudioRoutes,
                current = s.audioRoute,
                palette = palette,
                onSelect = { route ->
                    haptic.key()
                    manager.setAudioRoute(route)
                    showAudioOutputs = false
                },
                onDismiss = { showAudioOutputs = false }
            )
        }
    }
}

@Composable
private fun PipCallContent(
    manager: CallManager,
    palette: CallPalette,
    state: CallUiState
) {
    val active = state.phase == CallPhase.ACTIVE || state.phase == CallPhase.CONNECTING
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (state.video) ComposeColor.Black else palette.background),
        contentAlignment = Alignment.Center
    ) {
        when {
            state.video && active -> RemoteVideo(manager = manager, modifier = Modifier.fillMaxSize())
            state.video && state.phase == CallPhase.OUTGOING -> LocalVideoPreview(
                manager = manager,
                mirror = state.frontCamera,
                modifier = Modifier.fillMaxSize()
            )
            else -> {
                val context = LocalContext.current
                val app = context.applicationContext as? NanuChatApp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(8.dp)
                ) {
                    if (app != null) {
                        UserAvatar(
                            name = state.peerName,
                            userId = state.peerId,
                            store = app.container.avatars,
                            size = 88.dp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.peerName,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    CallStatusText(
                        state = state,
                        style = TextStyle(color = palette.textSecondary, fontSize = 12.sp),
                        palette = palette,
                        overVideo = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetRow(
    icon: ImageVector,
    label: String,
    tint: ComposeColor,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

private fun audioOutputIcon(route: AudioOutput): ImageVector = when (route) {
    AudioOutput.BLUETOOTH -> Icons.Filled.BluetoothAudio
    AudioOutput.WIRED -> Icons.Filled.Headphones
    AudioOutput.SPEAKER -> Icons.Filled.Speaker
    AudioOutput.EARPIECE -> Icons.Filled.PhoneInTalk
}

private fun audioOutputLabel(route: AudioOutput): String = when (route) {
    AudioOutput.BLUETOOTH -> "Bluetooth"
    AudioOutput.WIRED -> "Headphones"
    AudioOutput.SPEAKER -> "Speaker"
    AudioOutput.EARPIECE -> "Earpiece"
}

/**
 * WhatsApp-style stacked circular actions on the right side of the call
 * screen during calling (and over an active video call).
 */
@Composable
private fun CallSideActions(
    state: CallUiState,
    palette: CallPalette,
    overVideo: Boolean,
    modifier: Modifier = Modifier,
    onFlipCamera: () -> Unit,
    onAudio: () -> Unit,
    onMore: () -> Unit
) {
    val activeStyle = state.phase == CallPhase.ACTIVE || state.phase == CallPhase.CONNECTING
    val background = if (overVideo) ComposeColor(0xCC20272B) else palette.tonal
    val tint = if (overVideo) ComposeColor.White else palette.textPrimary
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (state.video && state.videoEnabled && (state.phase == CallPhase.OUTGOING || activeStyle)) {
            CircleButton(
                icon = Icons.Filled.Cameraswitch,
                contentDescription = if (state.frontCamera) {
                    "Flip to the back camera"
                } else {
                    "Flip to the front camera"
                },
                size = 44.dp,
                iconSize = 22.dp,
                background = background,
                tint = tint,
                onClick = onFlipCamera
            )
        }
        CircleButton(
            icon = audioOutputIcon(state.audioRoute),
            contentDescription = "Audio output: ${audioOutputLabel(state.audioRoute)}",
            size = 44.dp,
            iconSize = 22.dp,
            background = background,
            tint = tint,
            onClick = onAudio
        )
        if (state.phase == CallPhase.OUTGOING) {
            CircleButton(
                icon = Icons.Filled.MoreHoriz,
                contentDescription = "More options",
                size = 44.dp,
                iconSize = 22.dp,
                background = background,
                tint = tint,
                onClick = onMore
            )
        }
    }
}

/**
 * WhatsApp-style audio output chooser (Speaker / Bluetooth / Wired headphone /
 * Phone earpiece) shown from the call's audio button or More menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioOutputSheet(
    routes: List<AudioOutput>,
    current: AudioOutput,
    palette: CallPalette,
    onSelect: (AudioOutput) -> Unit,
    onDismiss: () -> Unit
) {
    val options = routes.ifEmpty { listOf(AudioOutput.SPEAKER) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sheet,
        contentColor = palette.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = "Audio output",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp)
            )
            options.forEach { route ->
                val selected = route == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.RadioButton) { onSelect(route) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = audioOutputIcon(route),
                        contentDescription = null,
                        tint = palette.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = when (route) {
                            AudioOutput.BLUETOOTH -> "Bluetooth"
                            AudioOutput.WIRED -> "Wired headphones"
                            AudioOutput.SPEAKER -> "Speaker"
                            AudioOutput.EARPIECE -> "Phone earpiece"
                        },
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = palette.green,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Bottom pill controls shown while an outgoing video call is still ringing. */
@Composable
private fun OutgoingVideoControls(
    state: CallUiState,
    onAudio: () -> Unit,
    onVideo: () -> Unit,
    onMute: () -> Unit,
    onEnd: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 18.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(ComposeColor(0xE612181C))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        VideoControlButton(
            icon = audioOutputIcon(state.audioRoute),
            contentDescription = "Audio output: ${audioOutputLabel(state.audioRoute)}",
            selected = state.audioRoute == AudioOutput.SPEAKER,
            background = ComposeColor(0xFF20272B),
            tint = ComposeColor.White,
            onClick = onAudio
        )
        VideoControlButton(
            icon = if (state.videoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
            contentDescription = if (state.videoEnabled) "Turn off video" else "Turn on video",
            selected = state.videoEnabled,
            background = ComposeColor(0xFF20272B),
            tint = ComposeColor.White,
            onClick = onVideo
        )
        VideoControlButton(
            icon = if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
            contentDescription = if (state.muted) "Unmute" else "Mute",
            selected = false,
            background = ComposeColor(0xFF20272B),
            tint = if (state.muted) ComposeColor(0xFFEA0038) else ComposeColor.White,
            onClick = onMute
        )
        VideoControlButton(
            icon = Icons.Filled.CallEnd,
            contentDescription = "End call",
            selected = false,
            background = ComposeColor(0xFFEA0038),
            tint = ComposeColor.White,
            onClick = onEnd
        )
    }
}

// ---------------------------------------------------------------------------
// Incoming call (WhatsApp "tap" layout)
// ---------------------------------------------------------------------------

@Composable
private fun IncomingContent(
    state: CallUiState,
    palette: CallPalette,
    onDecline: () -> Unit,
    onAnswer: (cameraOn: Boolean) -> Unit,
    onMessage: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as? NanuChatApp
    val store = app!!.container.avatars
    var answerVideoOn by remember(state.callId) { mutableStateOf(true) }
    var cameraGranted by remember(state.callId) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
    }
    LaunchedEffect(state.callId, state.video) {
        if (state.video && !cameraGranted) {
            cameraLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    val videoPreview = state.video && answerVideoOn && cameraGranted
    val overMedia = videoPreview
    val titleColor = if (overMedia) ComposeColor.White else palette.textPrimary
    val subColor = if (overMedia) ComposeColor(0xFFF7F8FA) else palette.textSecondary
    val labelColor = if (overMedia) ComposeColor(0xFFF7F8FA) else palette.textSecondary
    val shadow = if (overMedia) WhiteScrimShadow else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        if (videoPreview) {
            IncomingCameraPreview(modifier = Modifier.fillMaxSize())
            // Legibility scrims over the caller's own camera preview.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                ComposeColor(0x66000000),
                                ComposeColor(0x00000000),
                                ComposeColor(0x00000000),
                                ComposeColor(0x66000000)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(74.dp))
            Text(
                text = state.peerName,
                color = titleColor,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = shadow),
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (state.video) "Incoming video call" else "Incoming voice call",
                color = subColor,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = shadow)
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!state.video) {
                    Box(modifier = Modifier.offset(y = (-34).dp)) {
                        UserAvatar(
                            name = state.peerName,
                            userId = state.peerId,
                            store = store,
                            size = 200.dp
                        )
                    }
                } else {
                    TonalPill(
                        icon = if (answerVideoOn) Icons.Filled.VideocamOff else Icons.Filled.Videocam,
                        label = if (answerVideoOn) "Turn off your video" else "Turn on your video",
                        palette = palette,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = (-87).dp),
                        backgroundColor = if (videoPreview) {
                            ComposeColor(0xFF20272B).copy(alpha = 0.55f)
                        } else {
                            null
                        },
                        contentColor = if (overMedia) ComposeColor.White else palette.textPrimary,
                        onClick = { answerVideoOn = !answerVideoOn }
                    )
                    if (!videoPreview) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(y = 46.dp)
                        ) {
                            UserAvatar(
                                name = state.peerName,
                                userId = state.peerId,
                                store = store,
                                size = 200.dp
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CallActionButton(
                        icon = Icons.Filled.CallEnd,
                        contentDescription = "Decline call",
                        iconSize = 24.dp,
                        background = palette.red,
                        tint = palette.onRed,
                        boxWidth = 64.dp,
                        boxHeight = 52.dp,
                        circleSize = 52.dp,
                        onClick = onDecline
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Decline",
                        color = labelColor,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AcceptButton(
                        palette = palette,
                        contentDescription = if (state.video && !answerVideoOn) {
                            "Accept without video"
                        } else {
                            "Accept call"
                        },
                        boxWidth = 64.dp,
                        boxHeight = 52.dp,
                        circleSize = 52.dp,
                        iconSize = 24.dp,
                        onClick = { onAnswer(if (state.video) answerVideoOn else true) }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Swipe up to accept",
                        color = labelColor,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CallActionButton(
                        icon = Icons.Filled.Chat,
                        contentDescription = "Message",
                        iconSize = 24.dp,
                        background = palette.tonal,
                        tint = palette.textPrimary,
                        boxWidth = 64.dp,
                        boxHeight = 52.dp,
                        circleSize = 52.dp,
                        onClick = onMessage
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Message",
                        color = labelColor,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun IncomingCameraPreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val front = CameraSelector.Builder()
                    .requireLensFacing(CameraSelector.LENS_FACING_FRONT)
                    .build()
                val back = CameraSelector.Builder()
                    .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                    .build()
                val selector = when {
                    provider.hasCamera(front) -> front
                    provider.hasCamera(back) -> back
                    else -> front
                }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview)
            }.onFailure { Log.w("CallActivity", "incoming preview failed", it) }
        }, executor)
        onDispose {
            disposed = true
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }
    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

@Composable
private fun CallActionButton(
    icon: ImageVector,
    contentDescription: String,
    iconSize: Dp,
    background: ComposeColor,
    tint: ComposeColor,
    onClick: () -> Unit,
    boxWidth: Dp = 80.dp,
    boxHeight: Dp = 72.dp,
    circleSize: Dp = 68.dp
) {
    Box(
        modifier = Modifier
            .width(boxWidth)
            .height(boxHeight)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button) {
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun AcceptButton(
    palette: CallPalette,
    contentDescription: String,
    onClick: () -> Unit,
    boxWidth: Dp = 80.dp,
    boxHeight: Dp = 72.dp,
    circleSize: Dp = 68.dp,
    iconSize: Dp = 28.dp
) {
    val pulse = rememberInfiniteTransition(label = "acceptPulse")
    val ring by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "acceptRing"
    )
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 64.dp.toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .offset { IntOffset(0, dragY.roundToInt()) }
            .width(boxWidth)
            .height(boxHeight)
            .pointerInput(contentDescription) {
                detectVerticalDragGestures(
                    onDragStart = { dragY = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        dragY = (dragY + dragAmount).coerceAtMost(0f)
                    },
                    onDragEnd = {
                        val accepted = dragY <= -swipeThreshold
                        dragY = 0f
                        if (accepted) onClick()
                    },
                    onDragCancel = { dragY = 0f }
                )
            }
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button) {
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        // Pulsing halo behind the accept button (WA's tap_accept_pulse).
        Box(
            modifier = Modifier
                .size(circleSize + (circleSize * 0.5f) * ring)
                .clip(CircleShape)
                .background(palette.green.copy(alpha = (1f - ring) * 0.32f))
        )
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(palette.green),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = null,
                tint = palette.onGreen,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun TonalPill(
    icon: ImageVector,
    label: String,
    palette: CallPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: ComposeColor? = null,
    contentColor: ComposeColor? = null
) {
    val haptic = rememberWaHaptics()
    val fg = contentColor ?: palette.textPrimary
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(backgroundColor ?: palette.tonal)
            .clickable(role = Role.Button) {
                haptic.key()
                onClick()
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------

@Composable
private fun CallHeader(
    state: CallUiState,
    palette: CallPalette,
    overVideo: Boolean,
    onMinimise: () -> Unit,
    onMessage: () -> Unit
) {
    val activeStyle = state.phase == CallPhase.ACTIVE || state.phase == CallPhase.CONNECTING
    val showMessage = activeStyle

    val titleColor = if (overVideo) ComposeColor.White else palette.textPrimary
    val subColor = if (overVideo) ComposeColor(0xFFF7F8FA) else palette.textSecondary
    val shadow = if (overVideo) WhiteScrimShadow else null
    val buttonBg = if (overVideo) ComposeColor(0xFF20272B) else palette.tonal
    val buttonTint = if (overVideo) ComposeColor.White else palette.textPrimary

    val titleStyle = TextStyle(
        color = titleColor,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        shadow = shadow
    )
    val subStyle = TextStyle(
        color = subColor,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        textAlign = TextAlign.Center,
        shadow = shadow
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            CircleButton(
                icon = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Minimise call",
                size = 52.dp,
                iconSize = 24.dp,
                background = buttonBg,
                tint = buttonTint,
                onClick = onMinimise
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = state.peerName,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
            CallStatusText(
                state = state,
                style = subStyle,
                palette = palette,
                overVideo = overVideo
            )
        }

        Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (showMessage) {
                CircleButton(
                    icon = Icons.Filled.Chat,
                    contentDescription = "Message",
                    size = 52.dp,
                    iconSize = 24.dp,
                    background = buttonBg,
                    tint = buttonTint,
                    onClick = onMessage
                )
            }
        }
    }
}

@Composable
private fun CallStatusText(
    state: CallUiState,
    style: TextStyle,
    palette: CallPalette,
    overVideo: Boolean
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.phase, state.connectedAtMs) {
        while (state.phase == CallPhase.ACTIVE) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    if (state.phase == CallPhase.CONNECTING) {
        // WhatsApp shows the E2EE trust line while the media path connects.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(bottom = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = if (overVideo) ComposeColor(0xFFF7F8FA) else palette.textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "End-to-end encrypted",
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val text = when (state.phase) {
        CallPhase.OUTGOING -> if (state.remoteRinging) "Ringing…" else "Calling…"
        CallPhase.INCOMING -> if (state.video) "Incoming video call" else "Incoming voice call"
        CallPhase.CONNECTING -> "End-to-end encrypted"
        CallPhase.ACTIVE -> {
            val started = state.connectedAtMs ?: now
            val seconds = ((now - started).coerceAtLeast(0L)) / 1000L
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val sec = seconds % 60
            if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
            else String.format(java.util.Locale.US, "%d:%02d", m, sec)
        }
    }
    Text(
        text = text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 2.dp)
    )
}

// ---------------------------------------------------------------------------
// Avatars
// ---------------------------------------------------------------------------

@Composable
private fun CallAvatar(
    state: CallUiState,
    size: Dp,
    palette: CallPalette
) {
    val context = LocalContext.current
    val app = context.applicationContext as? NanuChatApp
    UserAvatar(
        name = state.peerName,
        userId = state.peerId,
        store = app!!.container.avatars,
        size = size
    )
}

// ---------------------------------------------------------------------------
// Active call controls (WhatsApp TwoLineControlButtons in CallControlCard)
// ---------------------------------------------------------------------------

@Composable
private fun ActiveControls(
    state: CallUiState,
    palette: CallPalette,
    onAudio: () -> Unit,
    onVideo: () -> Unit,
    onMute: () -> Unit,
    onMore: () -> Unit,
    onShare: () -> Unit,
    onEnd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(CallCardShape)
            .background(palette.card)
            .border(1.dp, palette.cardBorder, CallCardShape)
            .padding(24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            ControlButton(
                icon = audioOutputIcon(state.audioRoute),
                label = audioOutputLabel(state.audioRoute),
                contentDescription = "Audio output: ${audioOutputLabel(state.audioRoute)}",
                palette = palette,
                selected = state.audioRoute == AudioOutput.SPEAKER,
                onClick = onAudio
            )
            ControlButton(
                icon = if (state.video && !state.videoEnabled) Icons.Filled.VideocamOff else Icons.Filled.Videocam,
                label = "Video",
                contentDescription = if (state.video) {
                    if (state.videoEnabled) "Turn off video" else "Turn on video"
                } else {
                    "Turn on video"
                },
                palette = palette,
                selected = state.video && !state.videoEnabled,
                selectedTint = palette.redIcon,
                tintOverride = if (state.video && !state.videoEnabled) palette.redIcon else null,
                onClick = onVideo
            )
            ControlButton(
                icon = if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                label = if (state.muted) "Unmute" else "Mute",
                contentDescription = if (state.muted) "Unmute" else "Mute",
                palette = palette,
                selected = false,
                tintOverride = if (state.muted) palette.redIcon else null,
                onClick = onMute
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            ControlButton(
                icon = Icons.Filled.MoreHoriz,
                label = "More",
                contentDescription = "More options",
                palette = palette,
                selected = false,
                onClick = onMore
            )
            ControlButton(
                icon = Icons.Filled.ScreenShare,
                label = "Share",
                contentDescription = "Share screen",
                palette = palette,
                selected = false,
                onClick = onShare
            )
            ControlButton(
                icon = Icons.Filled.CallEnd,
                label = "End",
                contentDescription = "End call",
                palette = palette,
                selected = false,
                backgroundOverride = palette.red,
                tintOverride = palette.onRed,
                onClick = onEnd
            )
        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    palette: CallPalette,
    selected: Boolean,
    onClick: () -> Unit,
    selectedTint: ComposeColor? = null,
    tintOverride: ComposeColor? = null,
    backgroundOverride: ComposeColor? = null
) {
    val background = backgroundOverride ?: if (selected && selectedTint == null) {
        palette.selected
    } else {
        palette.tonal
    }
    val tint = tintOverride ?: if (selected && selectedTint == null) {
        palette.onSelected
    } else {
        palette.textPrimary
    }
    val haptic = rememberWaHaptics()
    Column(
        modifier = Modifier.width(80.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(80.dp)
                .height(72.dp)
                .semantics { this.contentDescription = contentDescription }
                .clickable(role = Role.Button) {
                    haptic.key()
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(background),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = label,
            color = palette.textPrimary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VideoActiveControls(
    state: CallUiState,
    onAudio: () -> Unit,
    onVideo: () -> Unit,
    onMute: () -> Unit,
    onMore: () -> Unit,
    onEnd: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 18.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(ComposeColor(0xE612181C))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        VideoControlButton(
            icon = Icons.Filled.MoreHoriz,
            contentDescription = "More options",
            selected = false,
            background = ComposeColor(0xFF20272B),
            tint = ComposeColor.White,
            onClick = onMore
        )
        VideoControlButton(
            icon = audioOutputIcon(state.audioRoute),
            contentDescription = "Audio output: ${audioOutputLabel(state.audioRoute)}",
            selected = state.audioRoute == AudioOutput.SPEAKER,
            background = ComposeColor(0xFF20272B),
            tint = ComposeColor.White,
            onClick = onAudio
        )
        VideoControlButton(
            icon = if (state.videoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
            contentDescription = if (state.videoEnabled) "Turn off video" else "Turn on video",
            selected = state.videoEnabled,
            background = ComposeColor(0xFF20272B),
            tint = ComposeColor.White,
            onClick = onVideo
        )
        VideoControlButton(
            icon = if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
            contentDescription = if (state.muted) "Unmute" else "Mute",
            selected = false,
            background = ComposeColor(0xFF20272B),
            tint = if (state.muted) ComposeColor(0xFFEA0038) else ComposeColor.White,
            onClick = onMute
        )
        VideoControlButton(
            icon = Icons.Filled.CallEnd,
            contentDescription = "End call",
            selected = false,
            background = ComposeColor(0xFFEA0038),
            tint = ComposeColor.White,
            onClick = onEnd
        )
    }
}

@Composable
private fun VideoControlButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    background: ComposeColor,
    tint: ComposeColor,
    onClick: () -> Unit
) {
    val haptic = rememberWaHaptics()
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (selected) ComposeColor(0xFFFFFFFF) else background)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button) {
                haptic.key()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) ComposeColor(0xFF0A1014) else tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun EndCallBar(
    overVideo: Boolean,
    palette: CallPalette,
    label: String,
    contentDescription: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CallActionButton(
            icon = Icons.Filled.CallEnd,
            contentDescription = contentDescription,
            iconSize = 28.dp,
            background = palette.red,
            tint = palette.onRed,
            onClick = onClick
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = label,
            color = if (overVideo) ComposeColor.White else palette.textPrimary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center
        )
    }
}

// ---------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------

@Composable
private fun CircleButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    background: ComposeColor,
    tint: ComposeColor,
    onClick: () -> Unit
) {
    val haptic = rememberWaHaptics()
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button) {
                haptic.key()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

// ---------------------------------------------------------------------------
// Video renderers
// ---------------------------------------------------------------------------

@Composable
private fun LocalCameraPiP(
    manager: CallManager,
    state: CallUiState,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(ComposeColor(0xFF20272B))
            .border(1.dp, ComposeColor(0x33FFFFFF), shape)
    ) {
        if (state.videoEnabled) {
            LocalVideoPreview(
                manager = manager,
                mirror = state.frontCamera,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.VideocamOff,
                    contentDescription = null,
                    tint = ComposeColor(0xCCFFFFFF),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun RemoteVideo(manager: CallManager, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val egl = remember { manager.eglContext() }
    if (egl == null) {
        Box(modifier = modifier)
        return
    }
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(egl, null)
            setEnableHardwareScaler(true)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        }
    }
    LaunchedEffect(renderer) { manager.attachRemoteRenderer(renderer) }
    DisposableEffect(renderer) {
        onDispose {
            manager.detachRemoteRenderer(renderer)
            runCatching { renderer.release() }
        }
    }
    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}

@Composable
private fun LocalVideoPreview(
    manager: CallManager,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val egl = remember { manager.eglContext() }
    if (egl == null) return
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(egl, null)
            setEnableHardwareScaler(true)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setMirror(mirror)
        }
    }
    renderer.setMirror(mirror)
    LaunchedEffect(renderer) { manager.attachLocalRenderer(renderer) }
    DisposableEffect(renderer) {
        onDispose {
            manager.detachLocalRenderer(renderer)
            runCatching { renderer.release() }
        }
    }
    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}
