package com.nanu.chat.signalpoc.call

enum class CallPhase {
    OUTGOING,
    INCOMING,
    CONNECTING,
    ACTIVE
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
    /** We asked the peer to switch and are waiting for their answer. */
    val outgoingUpgradePending: Boolean = false
)
