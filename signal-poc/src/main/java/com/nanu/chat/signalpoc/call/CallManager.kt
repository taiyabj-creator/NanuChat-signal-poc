package com.nanu.chat.signalpoc.call

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.R
import com.nanu.chat.signalpoc.ui.screen.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.UUID

/**
 * Owns one-to-one voice/video call signalling and the WebRTC peer connection.
 *
 * Signalling rides on the existing authenticated WebSocket: the server relays
 * call_start/call_incoming, call_answer, call_ice, call_decline and call_end
 * frames between the two accounts. Media itself is peer-to-peer (DTLS-SRTP
 * encrypted), so audio/video never passes through the NanuChat server.
 */
class CallManager(private val container: AppContainer) {

    companion object {
        private const val TAG = "CallManager"
        private const val RING_TIMEOUT_MS = 45_000L
        private const val NOTIFICATION_ID_INCOMING = 9001
        private const val CHANNEL_INCOMING = "incoming_calls"
    }

    private val appContext: Context get() = container.context
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** True while this device is in (or negotiating) a call. */
    fun isCallActive(): Boolean = _callState.value != null

    /** Removes the ringing notification once the call screen is visible. */
    fun clearIncomingNotification() = onMain { cancelIncomingNotification() }

    private val _callState = MutableStateFlow<CallUiState?>(null)
    val callState: StateFlow<CallUiState?> = _callState.asStateFlow()

    @Volatile
    private var eglBase: EglBase? = null

    @Volatile
    private var factory: PeerConnectionFactory? = null

    @Volatile
    private var audioDeviceModule: JavaAudioDeviceModule? = null

    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var localCapturer: CameraVideoCapturer? = null
    private var captureTextureHelper: SurfaceTextureHelper? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var remoteDescriptionSet = false
    private var pendingRemoteCandidates = mutableListOf<IceCandidate>()

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null

    private var ringtone: Ringtone? = null
    private var ringPlayer: MediaPlayer? = null
    private var ringbackPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var ringTimeoutJob: Job? = null
    private var disconnectJob: Job? = null

    @Volatile
    private var chosenAudioRoute: AudioOutput? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    private var pendingOfferSdp: String? = null
    private var pendingUpgradeOfferSdp: String? = null
    private var upgradeAcceptedForCallId: String? = null
    private var acceptWhenOfferArrives = false
    private var acceptCameraOn = true

    private val callSync = Any()
    private val pendingLocalCandidates = mutableListOf<IceCandidate>()
    private var offerSent = false

    // ---------------------------------------------------------------------
    // Persisted pending incoming call (survives process death while ringing)
    // ---------------------------------------------------------------------

    private fun persistIncoming(state: CallUiState, offer: String?) {
        if (state.outgoing) return
        container.prefs.edit()
            .putString("pending_call_id", state.callId)
            .putLong("pending_call_from", state.peerId)
            .putBoolean("pending_call_video", state.video)
            .putLong("pending_call_at", System.currentTimeMillis())
            .putString("pending_call_offer", offer)
            .apply()
    }

    private fun clearPersistedIncoming() {
        container.prefs.edit()
            .remove("pending_call_id")
            .remove("pending_call_from")
            .remove("pending_call_video")
            .remove("pending_call_at")
            .remove("pending_call_offer")
            .apply()
    }

    /**
     * Rebuilds the ringing state after the process was restarted by a
     * notification action. Ignored when a call is already in memory or the
     * stored ring is stale.
     */
    fun restorePendingIncomingIfNeeded() = onMain {
        if (_callState.value != null) return@onMain
        val prefs = container.prefs
        val callId = prefs.getString("pending_call_id", null) ?: return@onMain
        val fromId = prefs.getLong("pending_call_from", 0L)
        val at = prefs.getLong("pending_call_at", 0L)
        if (fromId <= 0L || System.currentTimeMillis() - at > RING_TIMEOUT_MS + 5000L) {
            clearPersistedIncoming()
            return@onMain
        }
        val video = prefs.getBoolean("pending_call_video", false)
        val offer = prefs.getString("pending_call_offer", null).orEmpty()
        val peerName = container.peerName(fromId) ?: "User $fromId"
        pendingOfferSdp = offer.takeIf { it.isNotBlank() }
        acceptWhenOfferArrives = false
        _callState.value = CallUiState(
            callId = callId,
            peerId = fromId,
            peerName = peerName,
            video = video,
            outgoing = false,
            phase = CallPhase.INCOMING,
            speakerOn = video,
            frontCamera = true
        )
        beginIncomingRinging(callId, video)
    }

    // ---------------------------------------------------------------------
    // Threading helpers
    // ---------------------------------------------------------------------

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun toast(text: String) {
        onMain {
            runCatching { Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show() }
        }
    }

    // ---------------------------------------------------------------------
    // Media engine
    // ---------------------------------------------------------------------

    /** Creates the shared EGL context/factory on the main thread. */
    fun ensureEngine() = onMain {
        if (factory != null) return@onMain
        try {
            if (eglBase == null) eglBase = EglBase.create()
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            val adm = JavaAudioDeviceModule.builder(appContext)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .createAudioDeviceModule()
            audioDeviceModule = adm
            factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .setVideoEncoderFactory(
                    DefaultVideoEncoderFactory(eglBase!!.eglBaseContext, true, true)
                )
                .setVideoDecoderFactory(
                    DefaultVideoDecoderFactory(eglBase!!.eglBaseContext)
                )
                .createPeerConnectionFactory()
        } catch (t: Throwable) {
            Log.e(TAG, "WebRTC engine init failed", t)
        }
    }

    /** Shared EGL context for SurfaceViewRenderers. */
    fun eglContext(): EglBase.Context? {
        if (Looper.myLooper() == Looper.getMainLooper()) ensureEngine()
        return eglBase?.eglBaseContext
    }

    // ---------------------------------------------------------------------
    // Public actions
    // ---------------------------------------------------------------------

    fun startOutgoing(peerId: Long, video: Boolean) = onMain {
        if (_callState.value != null) {
            toast("Already in a call")
            return@onMain
        }
        if (!container.hasSession()) return@onMain
        if (!hasPermission(Manifest.permission.RECORD_AUDIO) ||
            (video && !hasPermission(Manifest.permission.CAMERA))
        ) {
            toast(if (video) "Camera and microphone permissions are required" else "Microphone permission is required")
            return@onMain
        }
        ensureEngine()
        if (factory == null) {
            toast("Calling is unavailable on this device")
            return@onMain
        }
        val callId = UUID.randomUUID().toString()
        val peerName = container.peerName(peerId) ?: "User $peerId"
        chosenAudioRoute = null
        val initial = CallUiState(
            callId = callId,
            peerId = peerId,
            peerName = peerName,
            video = video,
            outgoing = true,
            phase = CallPhase.OUTGOING,
            speakerOn = video,
            frontCamera = true
        )
        _callState.value = initial
        clearPersistedIncoming()
        pendingOfferSdp = null
        pendingUpgradeOfferSdp = null
        upgradeAcceptedForCallId = null
        acceptWhenOfferArrives = false
        synchronized(callSync) {
            pendingLocalCandidates.clear()
            offerSent = false
        }
        resetMedia()
        startCallService()
        launchCallActivity()
        startRingTimeout(callId)

        val pc = createPeerConnection(video) ?: run {
            endInternal(callId, "failed", notifyPeer = false)
            toast("Could not start the call")
            return@onMain
        }
        addLocalTracks(pc, video)
        applyAudioRoute()
        startRingback()

        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onMain { endInternal(callId, "failed", notifyPeer = false) }
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        pendingOfferSdp = sdp.description
                        applyVideoBitrate(pc)
                        val payload = JSONObject()
                            .put("call_id", callId)
                            .put("to_user_id", peerId)
                            .put("video", video)
                            .put("sdp", sdp.description)
                        sendSignalWithRetry("call_start", payload) {
                            onMain {
                                endInternal(callId, "no_connection", notifyPeer = false)
                                toast("No connection")
                            }
                        }
                        val queued = synchronized(callSync) {
                            offerSent = true
                            val list = pendingLocalCandidates.toList()
                            pendingLocalCandidates.clear()
                            list
                        }
                        queued.forEach { sendIceCandidate(callId, it) }
                    }

                    override fun onSetFailure(error: String?) {
                        onMain {
                            endInternal(callId, "failed", notifyPeer = false)
                            toast("Could not start the call")
                        }
                    }
                }, sdp)
            }

            override fun onCreateFailure(error: String?) {
                onMain {
                    endInternal(callId, "failed", notifyPeer = false)
                    toast("Could not start the call")
                }
            }
        }, sdpConstraints())
    }

    /** Called by FCM when a call push arrives before the WebSocket delivery. */
    fun onPushIncoming(callId: String, fromUserId: Long, video: Boolean) = onMain {
        val current = _callState.value
        if (current != null) {
            if (current.callId == callId) return@onMain
            // Busy: tell the caller if the socket is up.
            container.chatRepository.sendCallSignal(
                "call_decline",
                JSONObject().put("call_id", callId).put("reason", "busy")
            )
            return@onMain
        }
        if (!container.hasSession()) return@onMain
        val peerName = container.peerName(fromUserId) ?: "User $fromUserId"
        pendingOfferSdp = null
        pendingUpgradeOfferSdp = null
        upgradeAcceptedForCallId = null
        acceptWhenOfferArrives = false
        _callState.value = CallUiState(
            callId = callId,
            peerId = fromUserId,
            peerName = peerName,
            video = video,
            outgoing = false,
            phase = CallPhase.INCOMING,
            speakerOn = video,
            frontCamera = true
        )
        persistIncoming(_callState.value!!, pendingOfferSdp)
        beginIncomingRinging(callId, video)
        // The real SDP offer arrives over the WebSocket as soon as the server
        // replays the pending call to the reconnected device.
    }

    /**
     * Accepts a ringing call. [cameraOn] = false answers a video call with the
     * camera off (the remote video is still received, matching WhatsApp's
     * "Turn off your video" option on the incoming screen).
     */
    fun acceptIncoming(cameraOn: Boolean = true) = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase != CallPhase.INCOMING) return@onMain
        val needsCamera = state.video && cameraOn
        if (!hasPermission(Manifest.permission.RECORD_AUDIO) ||
            (needsCamera && !hasPermission(Manifest.permission.CAMERA))
        ) {
            declineIncoming(reason = "permission_denied", silent = false)
            return@onMain
        }
        stopRinging()
        cancelIncomingNotification()
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        acceptCameraOn = cameraOn
        _callState.value = state.copy(
            phase = CallPhase.CONNECTING,
            videoEnabled = if (state.video) cameraOn else state.videoEnabled
        )
        startCallService()

        val offer = pendingOfferSdp
        if (offer.isNullOrBlank()) {
            acceptWhenOfferArrives = true
            return@onMain
        }
        answerWithOffer(state.callId, state.video, offer, startCamera = cameraOn)
    }

    fun declineIncoming(reason: String = "declined", silent: Boolean = true) = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase != CallPhase.INCOMING && state.phase != CallPhase.CONNECTING) return@onMain
        val callId = state.callId
        container.chatRepository.sendCallSignal(
            "call_decline",
            JSONObject().put("call_id", callId).put("reason", reason)
        )
        endInternal(callId, reason, notifyPeer = false)
        if (!silent) Unit
    }

    /** End button for outgoing/active calls. */
    fun hangup() = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase == CallPhase.INCOMING) {
            declineIncoming()
            return@onMain
        }
        val callId = state.callId
        val phase = state.phase
        val reason = if (phase != CallPhase.OUTGOING || pendingOfferSdp != null) {
            "ended"
        } else {
            "cancelled"
        }
        container.chatRepository.sendCallSignal(
            "call_end",
            JSONObject().put("call_id", callId).put("reason", reason)
        )
        endInternal(callId, reason, notifyPeer = false)
    }

    fun toggleMute() = onMain {
        val state = _callState.value ?: return@onMain
        val muted = !state.muted
        _callState.value = state.copy(muted = muted)
        localAudioTrack?.setEnabled(!muted)
    }

    fun toggleSpeaker() = onMain {
        val state = _callState.value ?: return@onMain
        val target = if (state.audioRoute == AudioOutput.SPEAKER) {
            listOf(
                AudioOutput.BLUETOOTH,
                AudioOutput.WIRED,
                AudioOutput.EARPIECE,
                AudioOutput.SPEAKER
            ).firstOrNull { it in state.availableAudioRoutes } ?: AudioOutput.EARPIECE
        } else {
            AudioOutput.SPEAKER
        }
        chosenAudioRoute = target
        applyAudioRoute()
    }

    /** Explicit audio output pick from the call's output menu. */
    fun setAudioRoute(route: AudioOutput) = onMain {
        if (_callState.value == null) return@onMain
        chosenAudioRoute = route
        applyAudioRoute()
    }

    /** Re-evaluates the audio route (for example after a Bluetooth grant). */
    fun refreshAudioRoute() = onMain {
        if (_callState.value != null) applyAudioRoute()
    }

    fun toggleVideo() = onMain {
        val state = _callState.value ?: return@onMain
        if (!state.video) return@onMain
        if (state.videoEnabled) {
            _callState.value = state.copy(videoEnabled = false)
            localVideoTrack?.setEnabled(false)
            return@onMain
        }
        if (localVideoTrack == null) {
            val pc = peerConnection ?: return@onMain
            if (!startLocalVideo(pc)) {
                toast("Could not start camera")
                return@onMain
            }
            if (chosenAudioRoute == AudioOutput.EARPIECE) chosenAudioRoute = null
            _callState.value = state.copy(videoEnabled = true)
            applyAudioRoute()
            startCallService()
            renegotiateOffer(pc, state.callId)
            return@onMain
        }
        _callState.value = state.copy(videoEnabled = true)
        localVideoTrack?.setEnabled(true)
        localRenderer?.let { renderer ->
            runCatching {
                localVideoTrack?.removeSink(renderer)
                localVideoTrack?.addSink(renderer)
            }
        }
    }

    /**
     * Upgrades an active voice call to video (WhatsApp's "Video" control on
     * the voice call screen). Both sides switch to video after renegotiation.
     */
    fun upgradeToVideo() = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase != CallPhase.ACTIVE || state.video) return@onMain
        if (state.outgoingUpgradePending) return@onMain
        if (!hasPermission(Manifest.permission.CAMERA)) {
            toast("Camera permission required")
            return@onMain
        }
        _callState.value = state.copy(outgoingUpgradePending = true)
        container.chatRepository.sendCallSignal(
            "call_upgrade_request",
            JSONObject().put("call_id", state.callId)
        )
        toast("Requesting video call…")
    }

    /** Peer accepted our voice-to-video request: start the camera and offer video. */
    private fun startAcceptedVideoUpgrade(callId: String) = onMain {
        val state = _callState.value ?: return@onMain
        if (state.callId != callId || state.phase != CallPhase.ACTIVE || state.video) return@onMain
        val pc = peerConnection ?: return@onMain
        if (localVideoTrack == null && !startLocalVideo(pc)) {
            _callState.value = state.copy(outgoingUpgradePending = false)
            container.chatRepository.sendCallSignal(
                "call_upgrade_decline",
                JSONObject().put("call_id", callId)
            )
            toast("Could not start camera")
            return@onMain
        }
        val current = _callState.value ?: state
        chosenAudioRoute = null
        _callState.value = current.copy(
            video = true,
            videoEnabled = true,
            outgoingUpgradePending = false
        )
        applyAudioRoute()
        startCallService()
        renegotiateOffer(pc, callId)
    }

    /** User accepted the peer's on-screen request to switch to video. */
    fun acceptVideoUpgrade() = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase != CallPhase.ACTIVE || !state.incomingUpgradeRequest) return@onMain
        _callState.value = state.copy(incomingUpgradeRequest = false)
        upgradeAcceptedForCallId = state.callId
        val offer = pendingUpgradeOfferSdp
        if (offer != null) {
            pendingUpgradeOfferSdp = null
            processVideoUpgradeOffer(state.callId, offer)
        } else {
            container.chatRepository.sendCallSignal(
                "call_upgrade_accept",
                JSONObject().put("call_id", state.callId)
            )
        }
    }

    /** User declined the peer's request to switch to video. */
    fun declineVideoUpgrade() = onMain {
        val state = _callState.value ?: return@onMain
        if (state.phase != CallPhase.ACTIVE || !state.incomingUpgradeRequest) return@onMain
        pendingUpgradeOfferSdp = null
        _callState.value = state.copy(incomingUpgradeRequest = false)
        container.chatRepository.sendCallSignal(
            "call_upgrade_decline",
            JSONObject().put("call_id", state.callId)
        )
    }

    /** Applies an accepted video-upgrade SDP offer and answers it with local media. */
    private fun processVideoUpgradeOffer(callId: String, sdp: String) {
        val state = _callState.value ?: return
        if (state.callId != callId || state.phase != CallPhase.ACTIVE || sdp.isEmpty()) return
        val pc = peerConnection ?: return
        chosenAudioRoute = null
        _callState.value = state.copy(
            video = true,
            videoEnabled = true,
            incomingUpgradeRequest = false
        )
        applyAudioRoute()
        startCallService()
        startLocalVideo(pc)
        val offer = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                onMain {
                    remoteDescriptionSet = true
                    flushPendingCandidates(pc)
                    pc.createAnswer(object : SimpleSdpObserver() {
                        override fun onCreateSuccess(answer: SessionDescription?) {
                            if (answer == null) return
                            pc.setLocalDescription(object : SimpleSdpObserver() {
                                override fun onSetSuccess() {
                                    onMain {
                                        applyVideoBitrate(pc)
                                        container.chatRepository.sendCallSignal(
                                            "call_upgrade_answer",
                                            JSONObject()
                                                .put("call_id", callId)
                                                .put("sdp", answer.description)
                                        )
                                    }
                                }
                            }, answer)
                        }
                    }, sdpConstraints())
                }
            }

            override fun onSetFailure(error: String?) {
                onMain { toast("Could not switch to video") }
            }
        }, offer)
    }

    private fun renegotiateOffer(pc: PeerConnection, callId: String) {
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onMain {
                            applyVideoBitrate(pc)
                            sendSignalWithRetry(
                                "call_upgrade",
                                JSONObject().put("call_id", callId).put("sdp", sdp.description)
                            ) { toast("Could not switch to video") }
                        }
                    }

                    override fun onSetFailure(error: String?) {
                        onMain { toast("Could not switch to video") }
                    }
                }, sdp)
            }

            override fun onCreateFailure(error: String?) {
                onMain { toast("Could not switch to video") }
            }
        }, sdpConstraints())
    }

    fun switchCamera() = onMain {
        val state = _callState.value ?: return@onMain
        val capturer = localCapturer ?: return@onMain
        val nextFront = !state.frontCamera
        runCatching {
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontFacing: Boolean) {
                    onMain {
                        _callState.value = _callState.value?.copy(frontCamera = isFrontFacing)
                        localRenderer?.setMirror(isFrontFacing)
                    }
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    onMain {
                        _callState.value = _callState.value?.copy(frontCamera = nextFront)
                    }
                }
            })
            _callState.value = state.copy(frontCamera = nextFront)
        }.onFailure { Log.w(TAG, "switch camera failed", it) }
    }

    // ---------------------------------------------------------------------
    // Signalling
    // ---------------------------------------------------------------------

    fun onSignal(type: String, payload: JSONObject) {
        onMain { handleSignal(type, payload) }
    }

    private fun handleSignal(type: String, payload: JSONObject) {
        when (type) {
            "call_incoming" -> {
                val callId = payload.optString("call_id")
                val fromId = payload.optLong("from_user_id", 0L)
                val video = payload.optBoolean("video", false)
                val sdp = payload.optString("sdp")
                if (callId.isEmpty() || fromId <= 0L || sdp.isEmpty()) return
                val current = _callState.value
                if (current == null) {
                    val peerName = container.peerName(fromId) ?: "User $fromId"
                    pendingOfferSdp = sdp
                    acceptWhenOfferArrives = false
                    _callState.value = CallUiState(
                        callId = callId,
                        peerId = fromId,
                        peerName = peerName,
                        video = video,
                        outgoing = false,
                        phase = CallPhase.INCOMING,
                        speakerOn = video,
                        frontCamera = true
                    )
                    persistIncoming(_callState.value!!, sdp)
                    beginIncomingRinging(callId, video)
                } else if (current.callId == callId) {
                    // Push placeholder upgraded with the real offer.
                    pendingOfferSdp = sdp
                    persistIncoming(current, sdp)
                    if (acceptWhenOfferArrives && current.phase == CallPhase.CONNECTING) {
                        acceptWhenOfferArrives = false
                        answerWithOffer(callId, current.video, sdp, startCamera = acceptCameraOn)
                    }
                } else if (current.phase == CallPhase.INCOMING || current.phase == CallPhase.OUTGOING) {
                    container.chatRepository.sendCallSignal(
                        "call_decline",
                        JSONObject().put("call_id", callId).put("reason", "busy")
                    )
                } else {
                    container.chatRepository.sendCallSignal(
                        "call_decline",
                        JSONObject().put("call_id", callId).put("reason", "busy")
                    )
                }
            }

            "call_answer" -> {
                val callId = payload.optString("call_id")
                val sdp = payload.optString("sdp")
                val state = _callState.value ?: return
                if (state.callId != callId || state.phase != CallPhase.OUTGOING) return
                val pc = peerConnection ?: return
                stopRingback()
                ringTimeoutJob?.cancel()
                ringTimeoutJob = null
                _callState.value = state.copy(phase = CallPhase.CONNECTING)
                val answer = SessionDescription(SessionDescription.Type.ANSWER, sdp)
                pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        remoteDescriptionSet = true
                        flushPendingCandidates(pc)
                    }

                    override fun onSetFailure(error: String?) {
                        onMain {
                            endInternal(callId, "failed", notifyPeer = true)
                            toast("Call failed to connect")
                        }
                    }
                }, answer)
            }

            "call_ringing" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId == callId && state.phase == CallPhase.OUTGOING) {
                    _callState.value = state.copy(remoteRinging = true)
                }
            }

            "call_ice" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                val candidate = IceCandidate(
                    payload.optString("sdp_mid"),
                    payload.optInt("sdp_mline_index", 0),
                    payload.optString("candidate")
                )
                val pc = peerConnection
                if (pc != null && remoteDescriptionSet) {
                    pc.addIceCandidate(candidate)
                } else {
                    pendingRemoteCandidates.add(candidate)
                }
            }

            "call_decline" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                val reason = payload.optString("reason", "declined")
                endInternal(callId, reason, notifyPeer = false)
                toast(
                    when (reason) {
                        "busy" -> "Contact is busy"
                        "no_answer" -> "No answer"
                        else -> "Call declined"
                    }
                )
            }

            "call_busy" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                endInternal(callId, "busy", notifyPeer = false)
                toast("Contact is on another call")
            }

            "call_unavailable" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                endInternal(callId, "unavailable", notifyPeer = false)
                toast("Contact unavailable")
            }

            "call_end", "call_ended" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                val reason = payload.optString("reason", "ended")
                endInternal(callId, reason, notifyPeer = false)
                if (type == "call_end") {
                    when (reason) {
                        "cancelled" -> toast("Missed call")
                        "declined" -> toast("Call declined")
                    }
                }
            }

            "call_upgrade_request" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId || state.phase != CallPhase.ACTIVE || state.video) return
                _callState.value = state.copy(incomingUpgradeRequest = true)
            }

            "call_upgrade_accept" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId || state.phase != CallPhase.ACTIVE ||
                    !state.outgoingUpgradePending
                ) return
                startAcceptedVideoUpgrade(callId)
            }

            "call_upgrade_decline" -> {
                val callId = payload.optString("call_id")
                val state = _callState.value ?: return
                if (state.callId != callId) return
                _callState.value = state.copy(outgoingUpgradePending = false)
                toast("Video call declined")
            }

            "call_upgrade" -> {
                val callId = payload.optString("call_id")
                val sdp = payload.optString("sdp")
                val state = _callState.value ?: return
                if (state.callId != callId || state.phase != CallPhase.ACTIVE || sdp.isEmpty()) return
                if (upgradeAcceptedForCallId == callId) {
                    processVideoUpgradeOffer(callId, sdp)
                } else {
                    // Offer without a consent handshake (e.g. an older client):
                    // still ask the user before turning on this camera.
                    pendingUpgradeOfferSdp = sdp
                    _callState.value = state.copy(incomingUpgradeRequest = true)
                }
            }

            "call_upgrade_answer" -> {
                val callId = payload.optString("call_id")
                val sdp = payload.optString("sdp")
                val state = _callState.value ?: return
                if (state.callId != callId || sdp.isEmpty()) return
                val pc = peerConnection ?: return
                val answer = SessionDescription(SessionDescription.Type.ANSWER, sdp)
                pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onMain {
                            remoteDescriptionSet = true
                            flushPendingCandidates(pc)
                        }
                    }

                    override fun onSetFailure(error: String?) {
                        onMain { toast("Could not switch to video") }
                    }
                }, answer)
            }
        }
    }

    // ---------------------------------------------------------------------
    // WebRTC setup
    // ---------------------------------------------------------------------

    private fun sdpConstraints(): MediaConstraints =
        MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }

    private fun createPeerConnection(video: Boolean): PeerConnection? {
        val f = factory ?: return null
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }
        val pc = f.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (newState == PeerConnection.IceConnectionState.CONNECTED ||
                    newState == PeerConnection.IceConnectionState.COMPLETED
                ) {
                    onMain {
                        disconnectJob?.cancel()
                        disconnectJob = null
                        applyVideoBitrate(peerConnection)
                        markActive(peerConnection)
                    }
                } else if (newState == PeerConnection.IceConnectionState.FAILED) {
                    onMain {
                        val state = _callState.value ?: return@onMain
                        endInternal(state.callId, "connection_lost", notifyPeer = true)
                        toast("Call connection lost")
                    }
                } else if (newState == PeerConnection.IceConnectionState.DISCONNECTED) {
                    onMain {
                        disconnectJob?.cancel()
                        disconnectJob = scope.launch {
                            delay(6000)
                            val state = _callState.value ?: return@launch
                            if (state.phase == CallPhase.ACTIVE) {
                                endInternal(state.callId, "connection_lost", notifyPeer = true)
                                toast("Call connection lost")
                            }
                        }
                    }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(candidate: IceCandidate?) {
                val c = candidate ?: return
                val candidateSdp = c.sdp ?: return
                if (candidateSdp.isEmpty()) return
                val state = _callState.value ?: return
                val delayCandidate = synchronized(callSync) {
                    if (state.outgoing && !offerSent) {
                        pendingLocalCandidates.add(c)
                        true
                    } else {
                        false
                    }
                }
                if (!delayCandidate) sendIceCandidate(state.callId, c)
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {}
            override fun onTrack(transceiver: RtpTransceiver?) {
                val mediaTrack = transceiver?.receiver?.track() ?: return
                if (mediaTrack is VideoTrack) {
                    onMain {
                        remoteVideoTrack?.removeSink(remoteRenderer)
                        remoteVideoTrack = mediaTrack
                        mediaTrack.setEnabled(true)
                        remoteRenderer?.let { renderer ->
                            runCatching { mediaTrack.addSink(renderer) }
                        }
                    }
                }
            }

            override fun onSelectedCandidatePairChanged(event: org.webrtc.CandidatePairChangeEvent?) {}
        })
        peerConnection = pc
        remoteDescriptionSet = false
        pendingRemoteCandidates.clear()
        remoteVideoTrack = null
        return pc
    }

    private fun createVideoCapturer(front: Boolean): Pair<CameraVideoCapturer?, String>? {
        val context = appContext
        val useCamera2 = Camera2Enumerator.isSupported(context)
        val enumerator: CameraEnumeratorCompat = if (useCamera2) {
            val e = Camera2Enumerator(context)
            object : CameraEnumeratorCompat {
                override fun deviceNames() = e.deviceNames
                override fun isFrontFacing(name: String) = e.isFrontFacing(name)
                override fun createCapturer(name: String) = e.createCapturer(name, null)
            }
        } else {
            val e = Camera1Enumerator(true)
            object : CameraEnumeratorCompat {
                override fun deviceNames() = e.deviceNames
                override fun isFrontFacing(name: String) = e.isFrontFacing(name)
                override fun createCapturer(name: String) = e.createCapturer(name, null)
            }
        }
        val names = enumerator.deviceNames().toList()
        if (names.isEmpty()) return null
        val chosen = names.firstOrNull { enumerator.isFrontFacing(it) == front }
            ?: names.firstOrNull { enumerator.isFrontFacing(it) != front }
            ?: return null
        val capturer = enumerator.createCapturer(chosen) ?: return null
        val actualFront = enumerator.isFrontFacing(chosen)
        return capturer to if (actualFront) "front" else "back"
    }

    private interface CameraEnumeratorCompat {
        fun deviceNames(): Array<String>
        fun isFrontFacing(name: String): Boolean
        fun createCapturer(name: String): CameraVideoCapturer?
    }

    private fun addLocalTracks(pc: PeerConnection, video: Boolean) {
        val f = factory ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        try {
            val source = f.createAudioSource(constraints)
            val track = f.createAudioTrack("nanuchat-audio", source)
            track.setEnabled(true)
            audioSource = source
            localAudioTrack = track
            pc.addTrack(track, listOf("nanuchat-stream"))
        } catch (t: Throwable) {
            Log.e(TAG, "audio track failed", t)
        }
        if (video) startLocalVideo(pc)
    }

    /**
     * Creates the camera capturer and video track (if not already running) and
     * adds it to [pc]. Shared by initial video calls, camera-on after accepting
     * with video off, and voice-to-video upgrades.
     */
    private fun startLocalVideo(pc: PeerConnection): Boolean {
        val f = factory ?: return false
        if (localVideoTrack != null) return true
        return try {
            val vs = f.createVideoSource(false)
            val vt = f.createVideoTrack("nanuchat-video", vs)
            vt.setEnabled(true)
            videoSource = vs
            localVideoTrack = vt
            val state = _callState.value
            val front = state?.frontCamera ?: true
            val created = createVideoCapturer(front)
            val capturer = created?.first
            if (capturer != null) {
                localCapturer = capturer
                val actualFront = created.second == "front"
                if (state != null && state.frontCamera != actualFront) {
                    _callState.value = state.copy(frontCamera = actualFront)
                }
                // Stream WebRTC requires the capturer to be initialized
                // with a SurfaceTextureHelper + the video source's
                // CapturerObserver before startCapture.
                val helper = SurfaceTextureHelper.create(
                    "NanuCapture",
                    eglBase?.eglBaseContext
                )
                captureTextureHelper = helper
                capturer.initialize(helper, appContext, vs.capturerObserver)
                // HD capture (720p) keeps full-screen video calls sharp instead
                // of stretching a 480p stream across the display.
                runCatching { capturer.startCapture(1280, 720, 30) }
                    .onFailure {
                        Log.w(TAG, "720p capture failed, falling back to 480p", it)
                        runCatching { capturer.startCapture(640, 480, 30) }
                    }
            }
            pc.addTrack(vt, listOf("nanuchat-stream"))
            applyVideoBitrate(pc)
            localRenderer?.let { renderer ->
                renderer.setMirror((_callState.value?.frontCamera ?: front))
                runCatching { vt.addSink(renderer) }
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "video track failed", t)
            false
        }
    }

    private fun answerWithOffer(
        callId: String,
        video: Boolean,
        offerSdp: String,
        startCamera: Boolean = true
    ) {
        ensureEngine()
        val pc = createPeerConnection(video) ?: run {
            endInternal(callId, "failed", notifyPeer = true)
            toast("Call failed to connect")
            return
        }
        addLocalTracks(pc, video && startCamera)
        applyAudioRoute()
        val offer = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                flushPendingCandidates(pc)
                onMain {
                    val state = _callState.value ?: return@onMain
                    if (state.callId != callId) return@onMain
                    pc.createAnswer(object : SimpleSdpObserver() {
                        override fun onCreateSuccess(answer: SessionDescription?) {
                            if (answer == null) {
                                onMain {
                                    endInternal(callId, "failed", notifyPeer = true)
                                    toast("Call failed to connect")
                                }
                                return
                            }
                            pc.setLocalDescription(object : SimpleSdpObserver() {
                                override fun onSetSuccess() {
                                    applyVideoBitrate(pc)
                                    sendSignalWithRetry(
                                        "call_answer",
                                        JSONObject()
                                            .put("call_id", callId)
                                            .put("sdp", answer.description)
                                    ) {
                                        onMain {
                                            endInternal(callId, "no_connection", notifyPeer = true)
                                            toast("No connection")
                                        }
                                    }
                                }

                                override fun onSetFailure(error: String?) {
                                    onMain {
                                        endInternal(callId, "failed", notifyPeer = true)
                                        toast("Call failed to connect")
                                    }
                                }
                            }, answer)
                        }

                        override fun onCreateFailure(error: String?) {
                            onMain {
                                endInternal(callId, "failed", notifyPeer = true)
                                toast("Call failed to connect")
                            }
                        }
                    }, sdpConstraints())
                }
            }

            override fun onSetFailure(error: String?) {
                onMain {
                    endInternal(callId, "failed", notifyPeer = true)
                    toast("Call failed to connect")
                }
            }
        }, offer)
    }

    private fun applyVideoBitrate(pc: PeerConnection?) {
        if (pc == null) return
        runCatching {
            for (sender in pc.senders) {
                if (sender.track() !is VideoTrack) continue
                val params = sender.parameters
                if (params.encodings.isEmpty()) continue
                params.encodings.forEach { enc ->
                    enc.minBitrateBps = 350_000
                    enc.maxBitrateBps = 2_500_000
                    enc.maxFramerate = 30
                }
                sender.parameters = params
            }
        }.onFailure { Log.w(TAG, "applyVideoBitrate failed", it) }
    }

    private fun flushPendingCandidates(pc: PeerConnection) {
        val queued = pendingRemoteCandidates.toList()
        pendingRemoteCandidates.clear()
        queued.forEach { runCatching { pc.addIceCandidate(it) } }
    }

    private fun sendIceCandidate(callId: String, c: IceCandidate) {
        val payload = JSONObject()
            .put("call_id", callId)
            .put("sdp_mid", c.sdpMid ?: "")
            .put("sdp_mline_index", c.sdpMLineIndex)
            .put("candidate", c.sdp ?: "")
        container.chatRepository.sendCallSignal("call_ice", payload)
    }

    /**
     * Signals the start/answer frame once the socket is up. A call answered
     * right after a cold start may race the WebSocket handshake, so retry for
     * a few seconds instead of failing the call.
     */
    private fun sendSignalWithRetry(type: String, payload: JSONObject, onFail: () -> Unit) {
        scope.launch {
            repeat(20) {
                if (container.chatRepository.sendCallSignal(type, payload)) return@launch
                delay(250)
            }
            onMain(onFail)
        }
    }

    private fun markActive(source: PeerConnection?) {
        if (source != null && source !== peerConnection) return
        val state = _callState.value ?: return
        if (state.phase == CallPhase.ACTIVE) return
        if (state.phase == CallPhase.INCOMING) return
        disconnectJob?.cancel()
        _callState.value = state.copy(
            phase = CallPhase.ACTIVE,
            connectedAtMs = System.currentTimeMillis()
        )
        stopRinging()
        stopRingback()
        startCallService()
        applyAudioRoute()
    }

    // ---------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) = onMain {
        localRenderer = renderer
        val state = _callState.value
        renderer.setMirror(state?.frontCamera ?: true)
        if (state?.videoEnabled != false) {
            localVideoTrack?.let { track ->
                runCatching {
                    track.removeSink(renderer)
                    track.addSink(renderer)
                }
            }
        }
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) = onMain {
        runCatching { localVideoTrack?.removeSink(renderer) }
        if (localRenderer === renderer) localRenderer = null
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) = onMain {
        remoteRenderer = renderer
        renderer.setMirror(false)
        remoteVideoTrack?.let { track ->
            runCatching {
                track.removeSink(renderer)
                track.addSink(renderer)
            }
        }
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) = onMain {
        runCatching { remoteVideoTrack?.removeSink(renderer) }
        if (remoteRenderer === renderer) remoteRenderer = null
    }

    // ---------------------------------------------------------------------
    // Incoming ring / notifications
    // ---------------------------------------------------------------------

    private fun startRingTimeout(callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            val state = _callState.value ?: return@launch
            if (state.callId == callId && state.phase == CallPhase.OUTGOING) {
                container.chatRepository.sendCallSignal(
                    "call_end",
                    JSONObject().put("call_id", callId).put("reason", "no_answer")
                )
                endInternal(callId, "no_answer", notifyPeer = false)
                toast("No answer")
            }
        }
    }

    private fun beginIncomingRinging(callId: String, video: Boolean) {
        startRinging(video)
        postIncomingNotification()
        startIncomingTimeout(callId)
        if (container.isAppInForeground()) {
            launchCallActivity()
        }
    }

    private fun startIncomingTimeout(callId: String) {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            val state = _callState.value ?: return@launch
            if (state.callId == callId && state.phase == CallPhase.INCOMING) {
                container.chatRepository.sendCallSignal(
                    "call_decline",
                    JSONObject().put("call_id", callId).put("reason", "no_answer")
                )
                endInternal(callId, "no_answer", notifyPeer = false)
            }
        }
    }

    private fun startRinging(video: Boolean) {
        stopRinging()
        // Bundled NanuChat ringtone (res/raw/call_ringtone.mp3), looped while
        // the call rings. Falls back to the system ringtone only if playback
        // of the bundled file fails.
        try {
            val uri = Uri.parse("android.resource://${appContext.packageName}/${R.raw.call_ringtone}")
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(appContext, uri)
                isLooping = true
                prepare()
                start()
            }
            ringPlayer = player
        } catch (t: Throwable) {
            Log.w(TAG, "bundled ringtone failed, using system ringtone", t)
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val r = RingtoneManager.getRingtone(appContext, uri)
                r.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                r.play()
                ringtone = r
            } catch (e: Throwable) {
                Log.w(TAG, "ringtone failed", e)
            }
        }
        if (container.vibrationEnabled()) {
            try {
                val v: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                        ?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (v != null && v.hasVibrator()) {
                    val pattern = longArrayOf(0, 800, 800)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v.vibrate(
                            VibrationEffect.createWaveform(pattern, 0),
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .build()
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        v.vibrate(pattern, 0)
                    }
                    vibrator = v
                }
            } catch (t: Throwable) {
                Log.w(TAG, "call vibration failed", t)
            }
        }
    }

    private fun stopRinging() {
        runCatching { ringPlayer?.stop() }
        runCatching { ringPlayer?.release() }
        ringPlayer = null
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    /**
     * Caller-side ringback tone (res/raw/call_ringback.wav, 2 s tone + 4 s
     * silence, looped). Plays through the active call route so it is heard in
     * the earpiece, on speaker, or through Bluetooth/wired headphones.
     */
    private fun startRingback() {
        stopRingback()
        try {
            val uri = Uri.parse("android.resource://${appContext.packageName}/${R.raw.call_ringback}")
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(appContext, uri)
                isLooping = true
                prepare()
                start()
            }
            ringbackPlayer = player
        } catch (t: Throwable) {
            Log.w(TAG, "ringback failed", t)
            stopRingback()
        }
    }

    private fun stopRingback() {
        runCatching { ringbackPlayer?.stop() }
        runCatching { ringbackPlayer?.release() }
        ringbackPlayer = null
    }

    private fun postIncomingNotification() {
        val state = _callState.value ?: return
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(CHANNEL_INCOMING) == null) {
                val channel = NotificationChannel(
                    CHANNEL_INCOMING,
                    "Incoming calls",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming voice and video calls"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val showIntent = Intent(appContext, CallActivity::class.java).apply {
            action = CallActivity.ACTION_SHOW_CALL
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val answerIntent = Intent(appContext, CallActivity::class.java).apply {
            action = CallActivity.ACTION_ANSWER_CALL
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val declineIntent = Intent(appContext, CallActivity::class.java).apply {
            action = CallActivity.ACTION_DECLINE_CALL
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val contentPI = PendingIntent.getActivity(appContext, 10, showIntent, flags)
        val answerPI = PendingIntent.getActivity(appContext, 11, answerIntent, flags)
        val declinePI = PendingIntent.getActivity(appContext, 12, declineIntent, flags)
        val label = if (state.video) "Incoming video call" else "Incoming voice call"
        val notification = NotificationCompat.Builder(appContext, CHANNEL_INCOMING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(state.peerName)
            .setContentText(label)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPI)
            .setFullScreenIntent(contentPI, true)
            .addAction(android.R.drawable.ic_menu_call, "Answer", answerPI)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePI)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID_INCOMING, notification) }
    }

    private fun cancelIncomingNotification() {
        runCatching {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID_INCOMING)
        }
    }

    private fun launchCallActivity() {
        runCatching {
            val intent = Intent(appContext, CallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            appContext.startActivity(intent)
        }.onFailure { Log.w(TAG, "launch CallActivity failed", it) }
    }

    private fun startCallService() {
        runCatching { CallService.start(appContext) }
    }

    private fun stopCallService() {
        runCatching { CallService.stop(appContext) }
    }

    // ---------------------------------------------------------------------
    // Audio routing
    // ---------------------------------------------------------------------

    /**
     * Resolves the current output (Bluetooth > wired > speaker/earpiece by
     * default, or the user's explicit pick), registers for headset hot-plug
     * changes and applies the route to the Android audio stack.
     */
    private fun applyAudioRoute() {
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            registerAudioDeviceCallback(am)
            val state = _callState.value ?: return
            val available = computeAvailableOutputs(am, state.video)
            val requested = chosenAudioRoute
            val effective = if (requested != null && requested in available) {
                requested
            } else {
                // Auto route is recomputed on every device change so a newly
                // connected headset wins unless the user explicitly picked an
                // output that is still available.
                autoPreferredOutput(available, state.video)
            }
            @Suppress("DEPRECATION")
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            routeToOutput(am, effective)
            if (state.audioRoute != effective ||
                state.availableAudioRoutes != available ||
                state.speakerOn != (effective == AudioOutput.SPEAKER)
            ) {
                _callState.value = state.copy(
                    audioRoute = effective,
                    availableAudioRoutes = available,
                    speakerOn = effective == AudioOutput.SPEAKER
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "audio route failed", t)
        }
    }

    private fun hasOutputDevice(am: AudioManager, vararg types: Int): Boolean {
        return try {
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            devices.any { d -> types.any { it == d.type } }
        } catch (t: Throwable) {
            false
        }
    }

    private fun hasBluetoothOutput(am: AudioManager): Boolean {
        val hasLegacy = hasOutputDevice(
            am,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        )
        val hasBle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasOutputDevice(am, AudioDeviceInfo.TYPE_BLE_HEADSET)
        } else {
            false
        }
        return hasLegacy || hasBle
    }

    private fun hasWiredOutput(am: AudioManager): Boolean = hasOutputDevice(
        am,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET
    )

    private fun computeAvailableOutputs(am: AudioManager, @Suppress("UNUSED_PARAMETER") video: Boolean): List<AudioOutput> {
        val list = mutableListOf<AudioOutput>()
        if (hasBluetoothOutput(am)) list += AudioOutput.BLUETOOTH
        if (hasWiredOutput(am)) list += AudioOutput.WIRED
        list += AudioOutput.SPEAKER
        list += AudioOutput.EARPIECE
        return list
    }

    private fun autoPreferredOutput(available: List<AudioOutput>, video: Boolean): AudioOutput {
        // A connected headset always wins, even on a video call: the user
        // explicitly connected earbuds to hear the call privately.
        if (AudioOutput.BLUETOOTH in available) return AudioOutput.BLUETOOTH
        if (AudioOutput.WIRED in available) return AudioOutput.WIRED
        if (video) return AudioOutput.SPEAKER
        if (AudioOutput.EARPIECE in available) return AudioOutput.EARPIECE
        return AudioOutput.SPEAKER
    }

    private fun routeToOutput(am: AudioManager, output: AudioOutput) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = am.availableCommunicationDevices
            val preferredTypes = when (output) {
                AudioOutput.BLUETOOTH -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    listOf(
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                        AudioDeviceInfo.TYPE_BLE_HEADSET
                    )
                } else {
                    listOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
                }
                AudioOutput.WIRED -> listOf(
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET
                )
                AudioOutput.SPEAKER -> listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                AudioOutput.EARPIECE -> listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            }
            val match = preferredTypes.firstNotNullOfOrNull { type ->
                devices.firstOrNull { it.type == type }
            }
            if (output == AudioOutput.BLUETOOTH && match == null) {
                // A2DP may be connected before the HAL exposes SCO/BLE as a
                // communication device: kick the legacy SCO handshake instead
                // of silently falling back to the loudspeaker.
                legacyRoute(am, output)
                return
            }
            val target = match
                ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?: devices.firstOrNull()
            if (target != null) {
                val ok = am.setCommunicationDevice(target)
                if (!ok && output == AudioOutput.BLUETOOTH) {
                    legacyRoute(am, output)
                }
            } else if (output == AudioOutput.BLUETOOTH) {
                legacyRoute(am, output)
            }
            return
        }
        legacyRoute(am, output)
    }

    @Suppress("DEPRECATION")
    private fun legacyRoute(am: AudioManager, output: AudioOutput) {
        when (output) {
            AudioOutput.BLUETOOTH -> {
                runCatching { am.startBluetoothSco() }
                am.isBluetoothScoOn = true
                am.isSpeakerphoneOn = false
            }
            AudioOutput.WIRED -> {
                runCatching { am.stopBluetoothSco() }
                am.isBluetoothScoOn = false
                am.isSpeakerphoneOn = false
            }
            AudioOutput.SPEAKER -> {
                runCatching { am.stopBluetoothSco() }
                am.isBluetoothScoOn = false
                am.isSpeakerphoneOn = true
            }
            AudioOutput.EARPIECE -> {
                runCatching { am.stopBluetoothSco() }
                am.isBluetoothScoOn = false
                am.isSpeakerphoneOn = false
            }
        }
    }

    private fun registerAudioDeviceCallback(am: AudioManager) {
        if (audioDeviceCallback != null) return
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                onMain { if (_callState.value != null) applyAudioRoute() }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                onMain { if (_callState.value != null) applyAudioRoute() }
            }
        }
        audioDeviceCallback = callback
        runCatching { am.registerAudioDeviceCallback(callback, mainHandler) }
            .onFailure {
                Log.w(TAG, "audio device callback registration failed", it)
                audioDeviceCallback = null
            }
    }

    private fun resetAudioRoute() {
        try {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioDeviceCallback?.let {
                runCatching { am.unregisterAudioDeviceCallback(it) }
            }
            audioDeviceCallback = null
            chosenAudioRoute = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            runCatching { am.stopBluetoothSco() }
            @Suppress("DEPRECATION")
            am.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            am.mode = AudioManager.MODE_NORMAL
        } catch (t: Throwable) {
            Log.w(TAG, "audio route reset failed", t)
        }
    }

    // ---------------------------------------------------------------------
    // Cleanup
    // ---------------------------------------------------------------------

    private fun resetMedia() {
        disconnectJob?.cancel()
        disconnectJob = null
        pendingRemoteCandidates.clear()
        remoteDescriptionSet = false
        remoteVideoTrack = null
        runCatching { localCapturer?.stopCapture() }
        runCatching { localCapturer?.dispose() }
        localCapturer = null
        runCatching { captureTextureHelper?.dispose() }
        captureTextureHelper = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
    }

    private fun logCallEnd(state: CallUiState, reason: String) {
        runCatching {
            val unansweredReasons = setOf(
                "no_answer", "cancelled", "declined", "busy", "unavailable",
                "permission_denied", "answered_elsewhere",
                "failed", "no_connection", "connection_lost"
            )
            val answered = reason !in unansweredReasons && (
                state.phase == CallPhase.ACTIVE ||
                    state.phase == CallPhase.CONNECTING ||
                    state.connectedAtMs != null
                )
            val answeredElsewhere = !state.outgoing &&
                state.phase == CallPhase.INCOMING &&
                reason == "answered_elsewhere"
            val missed = !state.outgoing && !answered && !answeredElsewhere
            val duration = if (answered) {
                val started = state.connectedAtMs ?: System.currentTimeMillis()
                ((System.currentTimeMillis() - started).coerceAtLeast(0L)) / 1000L
            } else {
                0L
            }
            container.callLogStore.add(
                CallLogEntry(
                    id = container.callLogStore.newId(),
                    peerId = state.peerId,
                    peerName = state.peerName,
                    video = state.video,
                    outgoing = state.outgoing,
                    missed = missed,
                    answeredElsewhere = answeredElsewhere,
                    answered = answered,
                    durationSec = duration,
                    timestamp = System.currentTimeMillis(),
                    reason = reason
                )
            )
        }.onFailure { Log.w(TAG, "call log write failed", it) }
    }

    private fun endInternal(callId: String, reason: String, notifyPeer: Boolean) {
        val state = _callState.value
        if (notifyPeer && state != null && state.callId == callId) {
            container.chatRepository.sendCallSignal(
                "call_end",
                JSONObject().put("call_id", callId).put("reason", reason)
            )
        }
        if (state != null && state.callId == callId) {
            logCallEnd(state, reason)
        }
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
        stopRinging()
        stopRingback()
        cancelIncomingNotification()
        stopCallService()
        clearPersistedIncoming()
        resetMedia()
        resetAudioRoute()
        pendingOfferSdp = null
        pendingUpgradeOfferSdp = null
        upgradeAcceptedForCallId = null
        acceptWhenOfferArrives = false
        if (_callState.value?.callId == callId) {
            _callState.value = null
        }
        // If the call ended while the app was in the background, drop the
        // socket again now that nothing needs it.
        if (!container.isAppInForeground()) {
            runCatching { container.chatRepository.stop() }
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
