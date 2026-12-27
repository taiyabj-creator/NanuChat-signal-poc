package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.ui.model.ConversationUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One-off messages for the backup/restore UI. */
sealed interface BackupEvent {
    data class Info(val message: String) : BackupEvent
    /** A restore was staged; the process must restart to apply it. */
    data object RestoreStaged : BackupEvent
}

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

    /** Shared profile picture cache for the list rows. */
    val avatars = container.avatars

    private val baseState: StateFlow<ConversationsUiState> = combine(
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
                    val unread = thread.count { !it.outgoing && it.readAt == null }
                    ConversationUi(
                        peerId = peer.id,
                        name = peer.username,
                        preview = when {
                            last == null -> "Say hello - messages are end-to-end encrypted."
                            last.deletedForEveryone -> "This message was deleted"
                            else -> AttachmentEnvelope.preview(last.body)
                        },
                        timestamp = last?.timestamp ?: 0L,
                        outgoing = last?.outgoing ?: false,
                        status = last?.status.orEmpty(),
                        readAt = last?.readAt,
                        peerReadReceipts = peer.readReceipts,
                        deliveredAt = last?.deliveredAt,
                        messageCount = thread.size,
                        unreadCount = unread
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

    /**
     * Applies local pin/mute state and WhatsApp's ordering: pinned chats first
     * (newest pin at the top), then everything else by latest message.
     */
    val state: StateFlow<ConversationsUiState> = combine(
        baseState,
        container.pinnedChats,
        container.mutedChats,
        container.privacy
    ) { current, pinned, muted, privacy ->
        if (current !is ConversationsUiState.Ready) return@combine current
        val decorated = current.conversations.map { conversation ->
            // Blue ticks are reciprocal: hidden when either side disabled
            // read receipts.
            val receiptsVisible = privacy.readReceipts && conversation.peerReadReceipts
            conversation.copy(
                pinned = conversation.peerId in pinned,
                pinnedAt = pinned[conversation.peerId] ?: 0L,
                muted = conversation.peerId in muted,
                readAt = if (receiptsVisible) conversation.readAt else null
            )
        }
        val ordered = decorated.sortedWith(
            compareByDescending<ConversationUi> { it.pinned }
                .thenByDescending { if (it.pinned) it.pinnedAt else it.timestamp }
        )
        ConversationsUiState.Ready(ordered, current.connected)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ConversationsUiState.Loading
    )

    /** Pin or unpin a conversation from the long-press menu. */
    fun setPinned(peerId: Long, pinned: Boolean) = container.setChatPinned(peerId, pinned)

    /** Marks the whole conversation read, like WhatsApp's "Mark as read". */
    fun markRead(peerId: Long) = container.chatRepository.markConversationRead(peerId)

    /** Hides the conversation from the list ("Delete chat" on this device). */
    fun deleteChat(peerId: Long) = container.chatRepository.clearConversation(peerId)

    /** Mute or unmute a conversation's notifications. */
    fun setMuted(peerId: Long, muted: Boolean) = container.setChatMuted(peerId, muted)

    private val _signedOut = MutableStateFlow(false)
    val signedOut: StateFlow<Boolean> = _signedOut.asStateFlow()

    private val _backupEvents = MutableSharedFlow<BackupEvent>(extraBufferCapacity = 4)
    val backupEvents: SharedFlow<BackupEvent> = _backupEvents.asSharedFlow()

    init {
        repo.start()
    }

    /** Called on every entry/resume: catches messages missed while frozen. */
    fun onResume() {
        repo.refresh()
    }

    /** Creates an encrypted backup now (primary device only). */
    fun backupNow() {
        viewModelScope.launch {
            if (!container.isPrimaryDevice()) {
                _backupEvents.emit(
                    BackupEvent.Info("Backups are created on your primary device")
                )
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    container.backup.createAndSync(container.api, container.deviceId())
                }.getOrNull()
            }
            val message = when {
                result == null -> "Backup failed"
                result.exported && result.uploaded ->
                    "Backup saved to Download/NanuChat Backups and on the server"
                result.exported -> "Backup saved to Download/NanuChat Backups (server upload failed)"
                else -> "Backup saved (${result.size / 1024} KB)"
            }
            _backupEvents.emit(BackupEvent.Info(message))
        }
    }

    /** SAF folder URI so the restore picker opens inside the backup folder. */
    fun backupFolderDocumentUri(): android.net.Uri? =
        runCatching {
            container.backup.ensureBackupFolder()
            container.backup.backupFolderDocumentUri()
        }.getOrNull()

    /** Decrypts a picked backup and stages it for the next app start. */
    fun restoreBackup(bytes: ByteArray, password: String) {
        viewModelScope.launch {
            if (!container.isPrimaryDevice()) {
                _backupEvents.emit(
                    BackupEvent.Info("Restore backup is only available on your primary device")
                )
                return@launch
            }
            val staged = withContext(Dispatchers.IO) {
                container.backup.stageRestore(bytes, password)
            }
            _backupEvents.emit(
                if (staged) {
                    BackupEvent.RestoreStaged
                } else {
                    BackupEvent.Info("Restore failed: wrong password or corrupt file")
                }
            )
        }
    }

    fun signOut() {
        repo.stop()
        container.api.logout()
        container.clearSession()
        _signedOut.value = true
    }
}
