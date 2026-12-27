package com.nanu.chat.signalpoc.ui.model

/** Photo quality option for multi-photo sending. */
enum class PhotoQuality { Standard, HD }

/** One row in the conversation list. */
data class ConversationUi(
    val peerId: Long,
    val name: String,
    val preview: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: String,
    /** When the peer read the last outgoing message; drives the blue ticks. */
    val readAt: Long? = null,
    /** Peer's account-wide read-receipt preference (reciprocal visibility). */
    val peerReadReceipts: Boolean = true,
    /** Peer confirmed receipt of the last outgoing message. */
    val deliveredAt: Long? = null,
    val messageCount: Int,
    val unreadCount: Int = 0,
    /** Pinned to the top of the list. */
    val pinned: Boolean = false,
    /** Pinned timestamp, used to order the pinned block newest-first. */
    val pinnedAt: Long = 0L,
    /** Notifications muted for this chat. */
    val muted: Boolean = false
)
