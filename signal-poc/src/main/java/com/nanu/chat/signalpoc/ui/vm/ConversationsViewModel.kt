package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.ui.model.ConversationUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

sealed interface ConversationsUiState {
    data object Loading : ConversationsUiState
    data class Ready(
        val conversations: List<ConversationUi>,
        val connected: Boolean
    ) : ConversationsUiState

    data class Empty(val message: String) : ConversationsUiState
    data class Error(val message: String) : ConversationsUiState
}

/**
 * Conversation list derived from the shared [com.nanu.chat.signalpoc.data.ChatRepository]:
 * peers come from `GET /users`, previews from the SQLCipher cache.
 */
class ConversationsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.chatRepository

    val state: StateFlow<ConversationsUiState> = combine(
        repo.peers,
        repo.messages,
        repo.connected,
        repo.peersLoaded,
        repo.lastError
    ) { peers, messages, connected, loaded, error ->
        when {
            !loaded -> ConversationsUiState.Loading

            peers.isEmpty() && error != null ->
                ConversationsUiState.Error(error)

            peers.isEmpty() -> ConversationsUiState.Empty(
                "Waiting for the second account to sign in. " +
                    "Conversations appear here as soon as it registers."
            )

            else -> ConversationsUiState.Ready(
                conversations = peers.map { peer ->
                    val thread = messages.filter {
                        it.peerId == peer.id && !(it.deletedLocally && !it.deletedForEveryone)
                    }
                    val last = thread.lastOrNull()
                    ConversationUi(
                        peerId = peer.id,
                        name = peer.username,
                        preview = when {
                            last == null -> "Say hello — messages are end-to-end encrypted."
                            last.deletedForEveryone -> "This message was deleted"
                            else -> last.body
                        },
                        timestamp = last?.timestamp ?: 0L,
                        outgoing = last?.outgoing ?: false,
                        status = last?.status.orEmpty(),
                        messageCount = thread.size
                    )
                },
                connected = connected
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ConversationsUiState.Loading
    )

    private val _signedOut = MutableStateFlow(false)
    val signedOut: StateFlow<Boolean> = _signedOut.asStateFlow()

    init {
        repo.start()
    }

    /** Called on every entry/resume: catches messages missed while frozen. */
    fun onResume() {
        repo.refresh()
    }

    fun signOut() {
        repo.stop()
        container.clearSession()
        _signedOut.value = true
    }
}
