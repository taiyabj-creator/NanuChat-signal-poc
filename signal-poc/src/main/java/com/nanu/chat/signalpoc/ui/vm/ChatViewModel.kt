package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.net.Peer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ChatUiState {
    data object Loading : ChatUiState
    data class Ready(
        val peerName: String,
        val messages: List<ChatMessageEntity>,
        val connected: Boolean
    ) : ChatUiState
}

/** One-to-one conversation state for a single peer. */
class ChatViewModel(
    private val container: AppContainer,
    private val peerId: Long,
    private val fallbackName: String
) : ViewModel() {

    private val repo = container.chatRepository

    private val _readReceiptsEnabled = MutableStateFlow(container.readReceiptsEnabled())

    /** Mirrors the privacy preference so the chat menu can show its state. */
    val readReceiptsEnabled: StateFlow<Boolean> = _readReceiptsEnabled.asStateFlow()

    fun setReadReceiptsEnabled(enabled: Boolean) {
        container.setReadReceiptsEnabled(enabled)
        _readReceiptsEnabled.value = enabled
    }

    private val _presenceVisible = MutableStateFlow(container.presenceVisible())

    /** Mirrors the presence visibility preference so the chat menu can show its state. */
    val presenceVisible: StateFlow<Boolean> = _presenceVisible.asStateFlow()

    fun setPresenceVisible(enabled: Boolean) {
        container.setPresenceVisible(enabled)
        _presenceVisible.value = enabled
    }

    private val _replyingTo = MutableStateFlow<ChatMessageEntity?>(null)

    /** Message currently being quoted in the composer, if any. */
    val replyingTo: StateFlow<ChatMessageEntity?> = _replyingTo.asStateFlow()

    /** Typing indicator from the peer. */
    val peerTyping: StateFlow<Boolean> = repo.peerTyping

    /** Presence info for the peer. */
    val peerPresence: StateFlow<Peer?> = repo.peerPresence

    val state: StateFlow<ChatUiState> = combine(
        repo.messages,
        repo.peers,
        repo.connected
    ) { messages, peers, connected ->
        ChatUiState.Ready(
            peerName = peers.firstOrNull { it.id == peerId }?.username
                ?: fallbackName.ifBlank { "Conversation" },
            messages = messages.filter {
                // "Delete for me" hides the row locally; the tombstone itself
                // stays so a later sync cannot resurrect it.
                it.peerId == peerId && !(it.deletedLocally && !it.deletedForEveryone)
            },
            connected = connected
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState.Loading
    )

    init {
        // Suppresses the redundant notification while this conversation is open.
        container.setActivePeer(peerId)
        repo.start()
    }

    override fun onCleared() {
        container.clearActivePeer(peerId)
        super.onCleared()
    }

    /** Mirrors the old onResume catch-up for frozen background processes. */
    fun onResume() {
        repo.refresh()
        repo.markConversationRead(peerId)
    }

    /**
     * Called whenever inbound messages become visible. Marks the conversation
     * read locally and emits read receipts (subject to the privacy setting).
     */
    fun markRead() {
        repo.markConversationRead(peerId)
    }

    fun send(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        val replyTarget = _replyingTo.value?.serverId
        _replyingTo.value = null
        viewModelScope.launch {
            repo.stopTyping(peerId)
            repo.send(peerId, body, replyTarget)
        }
    }

    /** Call when the user starts typing in the composer. */
    fun onTypingStart() {
        repo.startTyping(peerId)
    }

    /** Call when the user stops typing (idle, send, or cancel). */
    fun onTypingStop() {
        repo.stopTyping(peerId)
    }

    /** Starts a quoted reply. Messages without a server ID cannot be quoted. */
    fun beginReply(message: ChatMessageEntity) {
        if (message.serverId == null || message.deletedForEveryone) return
        _replyingTo.value = message
    }

    fun cancelReply() {
        _replyingTo.value = null
    }

    /** Hides the message on this device only. */
    fun deleteForMe(message: ChatMessageEntity) {
        repo.deleteLocally(message.id)
        if (_replyingTo.value?.id == message.id) _replyingTo.value = null
    }

    /** Removes the message for both participants (sender only). */
    fun deleteForEveryone(message: ChatMessageEntity) {
        val serverId = message.serverId ?: return
        repo.deleteForEveryone(serverId)
        if (_replyingTo.value?.id == message.id) _replyingTo.value = null
    }
}
