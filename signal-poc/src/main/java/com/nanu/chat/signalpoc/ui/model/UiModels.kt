package com.nanu.chat.signalpoc.ui.model

/** One row in the conversation list. */
data class ConversationUi(
    val peerId: Long,
    val name: String,
    val preview: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: String,
    val messageCount: Int
)
