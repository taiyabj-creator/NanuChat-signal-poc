package com.nanu.chat.signalpoc.call

enum class CallPhase {
    OUTGOING,
    INCOMING,
    CONNECTING,
    ACTIVE
}

/** Where the call's audio should play. */
enum class AudioOutput {
    EARPIECE,
    SPEAKER,
    BLUETOOTH,
    WIRED
}

/** Everything the call UI needs to render, emitted by [CallManager]. */
data class CallUiState(
    val callId: String,
    val peerId: Long,
    val peerName: String,
    val video: Boolean,
    val outgoing: Boolean,
    val phase: CallPhase,
    val muted: Boolean = false,
    val speakerOn: Boolean = false,
    val videoEnabled: Boolean = true,
    val frontCamera: Boolean = true,
    val connectedAtMs: Long? = null,
    /** The peer asked to switch this voice call to video. */
    val incomingUpgradeRequest: Boolean = false,
    /** Peer's device has picked up the call and is ringing (caller side). */
    val remoteRinging: Boolean = false,
    /** Current audio output and the outputs the user can pick from. */
    val audioRoute: AudioOutput = AudioOutput.EARPIECE,
    val availableAudioRoutes: List<AudioOutput> = emptyList(),
    /** We asked the peer to switch and are waiting for their answer. */
    val outgoingUpgradePending: Boolean = false
)
