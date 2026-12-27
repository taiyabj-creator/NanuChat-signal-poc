package com.nanu.chat.signalpoc.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.call.CallLogEntry
import com.nanu.chat.signalpoc.data.AttachmentCrypto
import com.nanu.chat.signalpoc.data.AttachmentFiles
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import com.nanu.chat.signalpoc.net.Peer
import com.nanu.chat.signalpoc.ui.model.PhotoQuality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log
import kotlinx.coroutines.Dispatchers

sealed interface ChatUiState {
    data object Loading : ChatUiState
    data class Ready(
        val peerName: String,
        val messages: List<ChatMessageEntity>,
        val connected: Boolean,
        /** Whether the peer shares read receipts (reciprocal visibility). */
        val peerReadReceipts: Boolean = true,
        /** Whether the peer shares online/last-seen state. */
        val peerPresenceVisible: Boolean = true
    ) : ChatUiState
}

/** One-to-one conversation state for a single peer. */
class ChatViewModel(
    private val container: AppContainer,
    val peerId: Long,
    private val fallbackName: String
) : ViewModel() {
    companion object {
        private const val TAG = "ChatViewModel"

        /** Server upload ceiling: mirrors upload_size_limit (5 GiB, nginx 5g). */
        private const val SERVER_MAX_UPLOAD_BYTES = AttachmentCrypto.MAX_FILE_BYTES
    }

    private val repo = container.chatRepository

    /** Shared profile picture cache for the header and profile dialog. */
    val avatars = container.avatars

    /** Local sticker library shared with the composer's sticker tab. */
    val stickerStore = container.stickerStore

    /** Signed-in account, used to render the "you" avatar where needed. */
    val ownUserId: Long = container.userId()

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

    private val _muted = MutableStateFlow(container.isChatMuted(peerId))

    /** Per-chat mute flag, shown in the chat overflow menu. */
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    fun setMuted(muted: Boolean) {
        container.setChatMuted(peerId, muted)
        _muted.value = muted
    }

    /** Wallpaper preset for this chat, shared with Settings → Chats. */
    val wallpaper: StateFlow<com.nanu.chat.signalpoc.ui.theme.WallpaperPreset> = container.wallpaper

    /** Gallery photo wallpaper, when one is set. */
    val customWallpaper: StateFlow<java.io.File?> = container.customWallpaper

    /** AMOLED grade applied to the photo wallpaper. */
    val wallpaperAmoled: StateFlow<Boolean> = container.wallpaperAmoled

    fun setWallpaper(preset: com.nanu.chat.signalpoc.ui.theme.WallpaperPreset) {
        container.setWallpaper(preset)
    }

    fun setCustomWallpaper(file: java.io.File, amoled: Boolean) {
        container.setCustomWallpaper(file, amoled)
    }

    fun removeCustomWallpaper() {
        container.removeCustomWallpaper()
    }

    private val _replyingTo = MutableStateFlow<ChatMessageEntity?>(null)

    /** Message currently being quoted in the composer, if any. */
    val replyingTo: StateFlow<ChatMessageEntity?> = _replyingTo.asStateFlow()

    // ---------------------------------------------------------------------
    // Editing
    // ---------------------------------------------------------------------

    private val _editing = MutableStateFlow<ChatMessageEntity?>(null)

    /** Message currently being edited, if any. Composer prefills its text. */
    val editing: StateFlow<ChatMessageEntity?> = _editing.asStateFlow()

    /** Starts editing an outgoing message that has a server ID. */
    fun beginEdit(message: ChatMessageEntity) {
        if (!message.outgoing || message.serverId == null || message.deletedForEveryone) return
        _replyingTo.value = null
        _editing.value = message
    }

    fun cancelEdit() {
        _editing.value = null
    }

    /**
     * Commits the edit for the message in edit mode. On success the composer
     * exits edit mode; on failure it stays open with the text preserved.
     */
    fun submitEdit(newText: String) {
        val target = _editing.value ?: return
        val serverId = target.serverId ?: return
        val body = newText.trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            val ok = repo.editMessage(serverId, peerId, body)
            if (ok) _editing.value = null else _sendError.value = "Message could not be edited"
        }
    }

    // ---------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------

    private val _searchActive = MutableStateFlow(false)

    /** Whether the in-conversation search bar is showing. */
    val searchActive: StateFlow<Boolean> = _searchActive.asStateFlow()

    private val _searchQuery = MutableStateFlow("")

    /** Current search text. */
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

    /** Matching messages for the current query, newest first. */
    val searchResults: StateFlow<List<ChatMessageEntity>> = _searchResults.asStateFlow()

    private var searchJob: Job? = null

    fun openSearch() {
        _searchActive.value = true
    }

    fun closeSearch() {
        searchJob?.cancel()
        searchJob = null
        _searchActive.value = false
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    /** Debounced local search; runs off the main thread against the DAO. */
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(180)
            _searchResults.value = repo.search(peerId, trimmed)
        }
    }

    /** Typing indicator, only for this conversation's peer. */
    val peerTyping: StateFlow<Boolean> = repo.typingPeer
        .map { it == peerId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Presence for this conversation's peer, never another account's. */
    val peerPresence: StateFlow<Peer?> = repo.presenceByUser
        .map { it[peerId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<ChatUiState> = combine(
        repo.messages,
        repo.peers,
        repo.connected,
        repo.presenceByUser,
        container.privacy
    ) { messages, peers, connected, presence, privacy ->
        val peer = presence[peerId] ?: peers.firstOrNull { it.id == peerId }
        val peerReadReceipts = peer?.readReceipts ?: true
        val peerPresenceVisible = peer?.presenceVisible ?: true
        // Read receipts are reciprocal: if either side turns them off, neither
        // sees blue ticks. Strip the local read marker on outgoing rows so the
        // bubbles fall back to delivered ticks and message info hides the time.
        val receiptsVisible = privacy.readReceipts && peerReadReceipts
        ChatUiState.Ready(
            peerName = peers.firstOrNull { it.id == peerId }?.username
                ?: fallbackName.ifBlank { "Conversation" },
            messages = messages.filter {
                // "Delete for me" and "Clear chat" hide the row locally; the
                // tombstone itself stays so a later sync cannot resurrect it.
                it.peerId == peerId && !it.deletedLocally
            }.map { message ->
                if (message.outgoing && !receiptsVisible && message.readAt != null) {
                    message.copy(readAt = null)
                } else {
                    message
                }
            },
            connected = connected,
            peerReadReceipts = peerReadReceipts,
            peerPresenceVisible = peerPresenceVisible
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState.Loading
    )

    /** Local call history entries for this peer (shown as call bubbles). */
    val callLogs: StateFlow<List<CallLogEntry>> = container.callLogStore.entries
        .map { list -> list.filter { it.peerId == peerId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Active-conversation suppression lives here, tied to the screen's
     * lifecycle: the ViewModel is created once when the destination enters the
     * back stack, but the chat stops being "open" when the app goes to the
     * background or another activity (camera, editor) covers it. Registering
     * from ON_START/ON_STOP makes a return to an already-composed chat restore
     * suppression instead of clearing it permanently.
     */
    fun onScreenStarted() {
        container.setActivePeer(peerId)
        container.clearChatNotifications(peerId)
        markRead()
    }

    fun onScreenStopped() {
        container.clearActivePeer(peerId)
    }

    init {
        repo.start()
        // Keep the in-chat privacy switches in step with account-wide changes
        // made from Settings or another linked device.
        viewModelScope.launch {
            container.privacy.collect { prefs ->
                _readReceiptsEnabled.value = prefs.readReceipts
                _presenceVisible.value = prefs.presenceVisible
            }
        }
    }

    override fun onCleared() {
        // Leaving the conversation must also leave "typing": the idle timer
        // below runs in viewModelScope and is cancelled with this ViewModel.
        typingStopJob?.cancel()
        typingStopJob = null
        typingActive = false
        repo.stopTyping(peerId)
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

    /**
     * Clears notifications for this conversation when the chat screen is opened.
     */
    fun clearNotifications() {
        container.clearChatNotifications(peerId)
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

    private val _sendError = MutableStateFlow<String?>(null)

    /** One-shot user-facing failure (unreadable image, upload error). */
    val sendError: StateFlow<String?> = _sendError.asStateFlow()

    fun clearSendError() {
        _sendError.value = null
    }

    /**
     * Sends a picked photo or camera capture. Decoding/downscaling and the
     * upload itself run on the IO dispatcher, so the composer never blocks.
     */
    /** Remembers whether this device sends photos in HD by default. */
    val defaultPhotoQuality: PhotoQuality
        get() = if (container.hdPhotosByDefault()) PhotoQuality.HD else PhotoQuality.Standard

    fun setDefaultPhotoQuality(quality: PhotoQuality) {
        container.setHdPhotosByDefault(quality == PhotoQuality.HD)
    }

    /** Whether the current network policy allows auto-downloading received media. */
    fun autoDownloadMedia(): Boolean = container.shouldAutoDownloadMedia()

    fun sendImage(
        uri: android.net.Uri,
        quality: PhotoQuality = PhotoQuality.Standard,
        caption: String = "",
        viewOnce: Boolean = false
    ) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            val prepared = withContext(Dispatchers.IO) {
                val hd = quality == PhotoQuality.HD
                // WhatsApp's HD keeps the original detail: a 3K long edge and a
                // high JPEG quality. The server allows 50 MB and nginx 64 MB, so
                // the ceiling is only there to stop pathological files.
                val maxDimension = if (hd) 3072 else 1600
                val maxBytes = if (hd) 8 * 1024 * 1024 else com.nanu.chat.signalpoc.ui.util.MAX_CHAT_IMAGE_BYTES
                val bytes = com.nanu.chat.signalpoc.ui.util.loadChatImageBytes(
                    context,
                    uri,
                    maxDimension,
                    maxBytes,
                    if (hd) 92 else 85
                ) ?: return@withContext null
                val (width, height) = com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
                PreparedImage(
                    bytes = bytes,
                    width = width,
                    height = height,
                    name = com.nanu.chat.signalpoc.ui.util.displayName(context, uri)
                )
            }
            if (prepared == null) {
                _sendError.value = "That image could not be read"
                return@launch
            }
            _replyingTo.value = null
            val result = repo.sendImage(
                peerId = peerId,
                bytes = prepared.bytes,
                width = prepared.width,
                height = prepared.height,
                replyToServerId = replyTarget,
                fileName = prepared.name,
                hd = quality == PhotoQuality.HD,
                caption = caption.trim(),
                viewOnce = viewOnce
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "Photo failed to send" }
        }
    }

    /**
     * Sends a picked document (PDF, zip, office file, …) with a size guard.
     * The file is streamed to a scratch copy so multi-gigabyte documents never
     * need to fit in the app heap; [ChatRepository.sendDocumentFile] then
     * streams the encryption and upload straight from disk.
     */
    fun sendDocument(uri: android.net.Uri) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            val prepared = withContext(Dispatchers.IO) {
                val name = com.nanu.chat.signalpoc.ui.util.displayName(context, uri)
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val temp = AttachmentFiles.tempPlaintext(context)
                val outcome = copyUriToFile(context, uri, temp, SERVER_MAX_UPLOAD_BYTES)
                PreparedDocument(
                    file = outcome.file,
                    name = name,
                    mime = mime,
                    tooLarge = outcome.tooLarge
                )
            }
            if (prepared.file == null) {
                _sendError.value = if (prepared.tooLarge) {
                    "File is too large (max 5 GB)"
                } else {
                    "That file could not be read"
                }
                return@launch
            }
            _replyingTo.value = null
            val result = repo.sendDocumentFile(
                peerId = peerId,
                plaintext = prepared.file,
                fileName = prepared.name,
                mime = prepared.mime,
                replyToServerId = replyTarget
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "File failed to send" }
        }
    }

    /**
     * Sends photos that passed through the editor. Each item carries its own
     * crop/rotate/flip and caption, so a multi-photo selection can be edited
     * individually the way WhatsApp's composer does. The reply target is
     * attached to the first photo only.
     */
    fun sendEditedImages(
        items: List<Pair<android.net.Uri, com.nanu.chat.signalpoc.ui.util.PhotoEdit>>,
        quality: PhotoQuality = PhotoQuality.Standard
    ) {
        if (items.isEmpty()) return
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            val hd = quality == PhotoQuality.HD
            val preparedList = withContext(Dispatchers.IO) {
                items.mapNotNull { (uri, edit) ->
                    val bytes = com.nanu.chat.signalpoc.ui.util.renderChatPhoto(
                        context,
                        uri,
                        edit,
                        maxDimension = if (hd) 3072 else 1600,
                        maxBytes = if (hd) 8 * 1024 * 1024
                        else com.nanu.chat.signalpoc.ui.util.MAX_CHAT_IMAGE_BYTES,
                        startQuality = if (hd) 92 else 85
                    ) ?: return@mapNotNull null
                    val (width, height) = com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
                    PreparedImage(
                        bytes = bytes,
                        width = width,
                        height = height,
                        name = com.nanu.chat.signalpoc.ui.util.displayName(context, uri),
                        caption = edit.caption.trim()
                    )
                }
            }
            if (preparedList.isEmpty()) {
                _sendError.value = "Those images could not be read"
                return@launch
            }
            _replyingTo.value = null
            preparedList.forEachIndexed { index, prepared ->
                val result = repo.sendImage(
                    peerId = peerId,
                    bytes = prepared.bytes,
                    width = prepared.width,
                    height = prepared.height,
                    replyToServerId = if (index == 0) replyTarget else null,
                    fileName = prepared.name,
                    hd = hd,
                    caption = prepared.caption,
                    viewOnce = items[index].second.viewOnce
                )
                result.exceptionOrNull()?.let {
                    _sendError.value = it.message ?: "Photo failed to send"
                }
            }
        }
    }

    /**
     * Sends a finished voice recording. The bytes were captured to a cache file
     * by the composer; this hands them to the encrypted attachment path.
     */
    fun sendVoice(bytes: ByteArray, durationMs: Long) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            _replyingTo.value = null
            val result = repo.sendVoice(
                peerId = peerId,
                bytes = bytes,
                durationMs = durationMs,
                replyToServerId = replyTarget
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "Voice message failed to send" }
        }
    }

    /** Resolves (downloading if needed) the decrypted local file for media. */
    suspend fun loadAttachment(message: ChatMessageEntity): String? = repo.loadAttachment(message)

    /**
     * Copies a sticker from the conversation into the local sticker library,
     * matching WhatsApp's "Add to my stickers". The attachment may not be
     * downloaded yet, so its local path is resolved first.
     */
    /** True when this message's sticker is already in the local library. */
    suspend fun isStickerSaved(message: ChatMessageEntity): Boolean {
        val file = message.attachmentPath
            ?.let { java.io.File(it) }
            ?.takeIf { it.isFile }
            ?: repo.loadAttachment(message)
                ?.let { java.io.File(it) }
                ?.takeIf { it.isFile }
            ?: return false
        return withContext(Dispatchers.IO) { stickerStore.contains(file) }
    }

    suspend fun saveStickerFromMessage(message: ChatMessageEntity): Boolean {
        // A recorded path can be stale after cache eviction, so fall through to
        // a fresh download whenever the file is no longer on disk.
        val direct = message.attachmentPath
            ?.let { java.io.File(it) }
            ?.takeIf { it.isFile }
        val file = direct
            ?: repo.loadAttachment(message)
                ?.let { java.io.File(it) }
                ?.takeIf { it.isFile }
            ?: return false
        return withContext(Dispatchers.IO) { stickerStore.saveStickerFile(file) } != null
    }

    /**
     * Id of the library copy of this message's sticker, or null when it has not
     * been saved yet. Used by the sticker options sheet to drive favourites and
     * "remove sticker" without rescanning the whole library from the UI.
     */
    suspend fun savedStickerId(message: ChatMessageEntity): String? {
        val direct = message.attachmentPath
            ?.let { java.io.File(it) }
            ?.takeIf { it.isFile }
        val file = direct
            ?: repo.loadAttachment(message)
                ?.let { java.io.File(it) }
                ?.takeIf { it.isFile }
            ?: return null
        return withContext(Dispatchers.IO) { stickerStore.find(file) }?.id
    }

    /**
     * Saves the sticker into the library and returns its id (or the existing id
     * when it was already there), so the caller can add it to favourites.
     */
    suspend fun ensureStickerSaved(message: ChatMessageEntity): String? {
        val direct = message.attachmentPath
            ?.let { java.io.File(it) }
            ?.takeIf { it.isFile }
        val file = direct
            ?: repo.loadAttachment(message)
                ?.let { java.io.File(it) }
                ?.takeIf { it.isFile }
            ?: return null
        return withContext(Dispatchers.IO) {
            val existing = stickerStore.find(file)
            if (existing != null) existing.id else stickerStore.saveStickerFile(file)?.id
        }
    }

    /** Removes a sticker from the local library by id. */
    suspend fun removeSticker(id: String): Boolean = withContext(Dispatchers.IO) {
        stickerStore.removeById(id)
    }

    /**
     * Sends a sticker picked from an imported pack. Stickers travel on the same
     * encrypted attachment path as photos; the envelope only marks them so the
     * receiver renders a borderless sticker instead of a photo bubble.
     */
    fun sendSticker(file: java.io.File) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val bytes = withContext(Dispatchers.IO) {
                runCatching { file.readBytes() }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                _sendError.value = "That sticker could not be read"
                return@launch
            }
            val dims = withContext(Dispatchers.IO) {
                com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
            }
            _replyingTo.value = null
            val result = repo.sendImage(
                peerId = peerId,
                bytes = bytes,
                width = dims.first,
                height = dims.second,
                replyToServerId = replyTarget,
                fileName = "sticker.webp",
                mime = "image/webp",
                sticker = true
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "Sticker failed to send" }
        }
    }

    /**
     * Sends a GIF picked from the Giphy tab. The bytes are downloaded without
     * recompression so the animation survives; the envelope marks the mime as
     * image/gif and the receiver plays it inline.
     */
    fun sendGifFromUrl(url: String) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val bytes = withContext(Dispatchers.IO) {
                runCatching { downloadBytes(url) }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                _sendError.value = "That GIF could not be downloaded"
                return@launch
            }
            // The reverse proxy in front of the server rejects bodies over
            // 1 MiB. Giphy metadata is trusted for picker filtering, but a
            // second check here keeps a mismatch from surfacing as a raw 413.
            if (bytes.size > 1_000_000) {
                _sendError.value = "That GIF is too large to send"
                return@launch
            }
            val dims = withContext(Dispatchers.IO) {
                com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
            }
            _replyingTo.value = null
            val result = repo.sendImage(
                peerId = peerId,
                bytes = bytes,
                width = dims.first,
                height = dims.second,
                replyToServerId = replyTarget,
                fileName = "animation.gif",
                mime = "image/gif"
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "GIF failed to send" }
        }
    }

    private fun downloadBytes(url: String): ByteArray? {
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
        }
        return try {
            if (connection.responseCode !in 200..299) null
            else connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Sends a GIF. The bytes are read without recompression so the animation
     * survives; the envelope marks the mime as image/gif.
     */
    fun sendGif(uri: android.net.Uri) {
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                _sendError.value = "That GIF could not be read"
                return@launch
            }
            val dims = withContext(Dispatchers.IO) {
                com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
            }
            _replyingTo.value = null
            val result = repo.sendImage(
                peerId = peerId,
                bytes = bytes,
                width = dims.first,
                height = dims.second,
                replyToServerId = replyTarget,
                fileName = "animation.gif",
                mime = "image/gif"
            )
            result.exceptionOrNull()?.let { _sendError.value = it.message ?: "GIF failed to send" }
        }
    }

    /**
     * Sends a video captured in the in-app camera or picked from the gallery.
     * The source is streamed to a scratch plaintext file, its duration,
     * dimensions and tiny poster frame are extracted for the bubble, and the
     * file goes through the same encrypted attachment path as photos. Delegate
     * encryption/upload stream from disk, so large gallery clips are not read
     * into memory. With [videoNote] the round WhatsApp note variant is sent and
     * captions are ignored.
     */
    fun sendVideo(
        uri: android.net.Uri,
        caption: String = "",
        videoNote: Boolean = false,
        hd: Boolean = false
    ) {
        sendVideos(listOf(uri), caption = caption, videoNote = videoNote, hd = hd)
    }

    /**
     * Sends several picked or recorded videos one after another (first one
     * carries the caption and any reply target). Each clip streams through the
     * same encrypted attachment path as [sendVideo].
     */
    fun sendVideos(
        uris: List<android.net.Uri>,
        caption: String = "",
        videoNote: Boolean = false,
        hd: Boolean = false
    ) {
        if (uris.isEmpty()) return
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            uris.forEachIndexed { index, uri ->
                val prepared = withContext(Dispatchers.IO) {
                    val temp = AttachmentFiles.tempPlaintext(context)
                    val outcome = copyUriToFile(context, uri, temp, SERVER_MAX_UPLOAD_BYTES)
                    if (outcome.file == null) {
                        temp.delete()
                        return@withContext PreparedVideo(
                            file = null,
                            width = 0,
                            height = 0,
                            durationMs = 0L,
                            thumb = null,
                            name = "video.mp4",
                            mime = "video/mp4",
                            tooLarge = outcome.tooLarge
                        )
                    }
                    val rawName = uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
                    val name = if (rawName.endsWith(".mp4", ignoreCase = true)) rawName else "$rawName.mp4"
                    val retriever = android.media.MediaMetadataRetriever()
                    var width = 0
                    var height = 0
                    var durationMs = 0L
                    var thumb: String? = null
                    runCatching {
                        val filePath = uri.path
                        if (uri.scheme == "file" && filePath != null) {
                            retriever.setDataSource(filePath)
                        } else {
                            retriever.setDataSource(context, uri)
                        }
                        durationMs = retriever.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                        )?.toLongOrNull() ?: 0L
                        var w = retriever.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                        )?.toIntOrNull() ?: 0
                        var h = retriever.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                        )?.toIntOrNull() ?: 0
                        val rotation = retriever.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
                        )?.toIntOrNull() ?: 0
                        if (rotation == 90 || rotation == 270) {
                            val swap = w
                            w = h
                            h = swap
                        }
                        width = w
                        height = h
                        val frame = retriever.getFrameAtTime(0L)
                        if (frame != null) {
                            val longEdge = maxOf(frame.width, frame.height)
                            val maxEdge = 96
                            val scaled = if (longEdge > maxEdge) {
                                val s = maxEdge.toFloat() / longEdge
                                android.graphics.Bitmap.createScaledBitmap(
                                    frame,
                                    (frame.width * s).toInt().coerceAtLeast(1),
                                    (frame.height * s).toInt().coerceAtLeast(1),
                                    true
                                )
                            } else {
                                frame
                            }
                            val out = java.io.ByteArrayOutputStream()
                            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 45, out)
                            if (scaled !== frame) scaled.recycle()
                            frame.recycle()
                            thumb = android.util.Base64.encodeToString(
                                out.toByteArray(),
                                android.util.Base64.NO_WRAP
                            )
                        }
                    }
                    runCatching { retriever.release() }
                    PreparedVideo(
                        file = outcome.file,
                        width = width,
                        height = height,
                        durationMs = durationMs,
                        thumb = thumb,
                        name = name,
                        mime = "video/mp4",
                        tooLarge = false
                    )
                }
                if (prepared.file == null) {
                    _sendError.value = if (prepared.tooLarge) {
                        "That video is over 5 GB"
                    } else {
                        "That video could not be read"
                    }
                    return@launch
                }
                if (index == 0) _replyingTo.value = null
                val result = repo.sendVideoFile(
                    peerId = peerId,
                    plaintext = prepared.file,
                    width = prepared.width,
                    height = prepared.height,
                    durationMs = prepared.durationMs,
                    fileName = prepared.name,
                    mime = prepared.mime,
                    replyToServerId = if (index == 0) replyTarget else null,
                    hd = hd,
                    caption = if (videoNote || index > 0) "" else caption.trim(),
                    videoNote = videoNote,
                    thumb = prepared.thumb
                )
                result.exceptionOrNull()?.let { _sendError.value = it.message ?: "Video failed to send" }
            }
        }
    }

    /**
     * Sends the gallery picker's selection directly in the order it was picked,
     * matching WhatsApp's one-tap send from the Recents grid. Only the first
     * item carries the caption and reply target; each video still streams from
     * disk through the encrypted attachment upload path.
     */
    fun sendGalleryPicks(
        picks: List<Pair<android.net.Uri, Boolean>>,
        caption: String = "",
        hd: Boolean = false
    ) {
        if (picks.isEmpty()) return
        val replyTarget = _replyingTo.value?.serverId
        viewModelScope.launch {
            repo.stopTyping(peerId)
            val context = container.context
            var reply = replyTarget
            picks.forEachIndexed { index, (uri, isVideo) ->
                if (isVideo) {
                    val prepared = withContext(Dispatchers.IO) {
                        val temp = AttachmentFiles.tempPlaintext(context)
                        val outcome = copyUriToFile(context, uri, temp, SERVER_MAX_UPLOAD_BYTES)
                        if (outcome.file == null) {
                            temp.delete()
                            return@withContext PreparedVideo(
                                file = null,
                                width = 0,
                                height = 0,
                                durationMs = 0L,
                                thumb = null,
                                name = "video.mp4",
                                mime = "video/mp4",
                                tooLarge = outcome.tooLarge
                            )
                        }
                        val rawName = uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
                        val name = if (rawName.endsWith(".mp4", ignoreCase = true)) {
                            rawName
                        } else {
                            "$rawName.mp4"
                        }
                        val retriever = android.media.MediaMetadataRetriever()
                        var width = 0
                        var height = 0
                        var durationMs = 0L
                        var thumb: String? = null
                        runCatching {
                            val filePath = uri.path
                            if (uri.scheme == "file" && filePath != null) {
                                retriever.setDataSource(filePath)
                            } else {
                                retriever.setDataSource(context, uri)
                            }
                            durationMs = retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                            )?.toLongOrNull() ?: 0L
                            var w = retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                            )?.toIntOrNull() ?: 0
                            var h = retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                            )?.toIntOrNull() ?: 0
                            val rotation = retriever.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
                            )?.toIntOrNull() ?: 0
                            if (rotation == 90 || rotation == 270) {
                                val swap = w
                                w = h
                                h = swap
                            }
                            width = w
                            height = h
                            val frame = retriever.getFrameAtTime(0L)
                            if (frame != null) {
                                val longEdge = maxOf(frame.width, frame.height)
                                val maxEdge = 96
                                val scaled = if (longEdge > maxEdge) {
                                    val s = maxEdge.toFloat() / longEdge
                                    android.graphics.Bitmap.createScaledBitmap(
                                        frame,
                                        (frame.width * s).toInt().coerceAtLeast(1),
                                        (frame.height * s).toInt().coerceAtLeast(1),
                                        true
                                    )
                                } else {
                                    frame
                                }
                                val out = java.io.ByteArrayOutputStream()
                                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 45, out)
                                if (scaled !== frame) scaled.recycle()
                                frame.recycle()
                                thumb = android.util.Base64.encodeToString(
                                    out.toByteArray(),
                                    android.util.Base64.NO_WRAP
                                )
                            }
                        }
                        runCatching { retriever.release() }
                        PreparedVideo(
                            file = outcome.file,
                            width = width,
                            height = height,
                            durationMs = durationMs,
                            thumb = thumb,
                            name = name,
                            mime = "video/mp4",
                            tooLarge = false
                        )
                    }
                    if (prepared.file == null) {
                        _sendError.value = if (prepared.tooLarge) {
                            "That video is over 5 GB"
                        } else {
                            "That video could not be read"
                        }
                        return@forEachIndexed
                    }
                    if (index == 0) _replyingTo.value = null
                    val result = repo.sendVideoFile(
                        peerId = peerId,
                        plaintext = prepared.file,
                        width = prepared.width,
                        height = prepared.height,
                        durationMs = prepared.durationMs,
                        fileName = prepared.name,
                        mime = prepared.mime,
                        replyToServerId = reply,
                        hd = hd,
                        caption = if (index == 0) caption.trim() else "",
                        videoNote = false,
                        thumb = prepared.thumb
                    )
                    if (result.isSuccess) reply = null
                    result.exceptionOrNull()?.let {
                        _sendError.value = it.message ?: "Video failed to send"
                    }
                } else {
                    val prepared = withContext(Dispatchers.IO) {
                        val maxDimension = if (hd) 3072 else 1600
                        val maxBytes = if (hd) {
                            8 * 1024 * 1024
                        } else {
                            com.nanu.chat.signalpoc.ui.util.MAX_CHAT_IMAGE_BYTES
                        }
                        val bytes = com.nanu.chat.signalpoc.ui.util.loadChatImageBytes(
                            context,
                            uri,
                            maxDimension,
                            maxBytes,
                            if (hd) 92 else 85
                        ) ?: return@withContext null
                        val (width, height) =
                            com.nanu.chat.signalpoc.ui.util.imageDimensions(bytes)
                        PreparedImage(
                            bytes = bytes,
                            width = width,
                            height = height,
                            name = com.nanu.chat.signalpoc.ui.util.displayName(context, uri)
                        )
                    }
                    if (prepared == null) {
                        _sendError.value = "That image could not be read"
                        return@forEachIndexed
                    }
                    if (index == 0) _replyingTo.value = null
                    val result = repo.sendImage(
                        peerId = peerId,
                        bytes = prepared.bytes,
                        width = prepared.width,
                        height = prepared.height,
                        replyToServerId = reply,
                        fileName = prepared.name,
                        hd = hd,
                        caption = if (index == 0) caption.trim() else "",
                        viewOnce = false
                    )
                    if (result.isSuccess) reply = null
                    result.exceptionOrNull()?.let {
                        _sendError.value = it.message ?: "Photo failed to send"
                    }
                }
            }
        }
    }

    private data class PreparedImage(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val name: String,
        val caption: String = ""
    )

    private data class PreparedDocument(
        val file: java.io.File?,
        val name: String,
        val mime: String,
        val tooLarge: Boolean
    )

    private data class PreparedVideo(
        val file: java.io.File?,
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val thumb: String?,
        val name: String,
        val mime: String,
        val tooLarge: Boolean
    )

    /** Result of streaming a content URI into a scratch plaintext file. */
    private data class CopyOutcome(
        val file: java.io.File?,
        val tooLarge: Boolean = false
    )

    /**
     * Copies [uri] into [dest] in fixed-size chunks, refusing anything above
     * [maxBytes] before it can fill the device. Returns a null file when the
     * source cannot be opened; [CopyOutcome.tooLarge] distinguishes the limit.
     */
    private fun copyUriToFile(
        context: android.content.Context,
        uri: android.net.Uri,
        dest: java.io.File,
        maxBytes: Long
    ): CopyOutcome {
        return try {
            val source = context.contentResolver.openInputStream(uri)
                ?: return CopyOutcome(null)
            source.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        total += n
                        if (total > maxBytes) {
                            dest.delete()
                            return CopyOutcome(null, tooLarge = true)
                        }
                        output.write(buffer, 0, n)
                    }
                }
            }
            CopyOutcome(dest)
        } catch (e: Exception) {
            dest.delete()
            CopyOutcome(null)
        }
    }

    /** Uploads a new profile picture picked from the chat screen. */
    fun setAvatar(bytes: ByteArray) {
        viewModelScope.launch { container.avatars.setOwn(bytes) }
    }

    private var typingStopJob: kotlinx.coroutines.Job? = null
    private var typingActive = false

    /**
     * Call on every keystroke. It starts (or refreshes) the typing state and
     * schedules a "stopped typing" frame after a short pause, so the peer's
     * indicator disappears ~2.5 s after the last key instead of lingering until
     * the receiver's timeout.
     */
    fun onTypingStart() {
        if (!typingActive) {
            typingActive = true
            repo.startTyping(peerId)
        }
        typingStopJob?.cancel()
        typingStopJob = viewModelScope.launch {
            kotlinx.coroutines.delay(2_500)
            typingActive = false
            repo.stopTyping(peerId)
        }
    }

    /** Call when the user stops typing (idle, send, or cancel). */
    fun onTypingStop() {
        typingStopJob?.cancel()
        typingStopJob = null
        typingActive = false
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

    /** Clears the whole conversation on this device. */
    fun clearChat() {
        repo.clearConversation(peerId)
        _replyingTo.value = null
    }

    /** Creates an encrypted backup now and uploads it to the server. */
    fun backupNow() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { container.backup.createAndSync(container.api, container.deviceId()) }
                    .onFailure { Log.w(TAG, "backup failed", it) }
                    .getOrNull()
            }
            val message = when {
                result == null -> "Backup failed"
                result.exported && result.uploaded ->
                    "Backup saved to Download/NanuChat Backups and on the server"
                result.exported -> "Backup saved to Download/NanuChat Backups (server upload failed)"
                else -> "Backup saved (${result.size / 1024} KB)"
            }
            android.widget.Toast.makeText(container.context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Removes the message for both participants (sender only). */
    fun deleteForEveryone(message: ChatMessageEntity) {
        val serverId = message.serverId ?: return
        repo.deleteForEveryone(serverId)
        if (_replyingTo.value?.id == message.id) _replyingTo.value = null
    }

    /** Toggles the shared pinned state of a message (synced to both sides and all devices). */
    fun setPinned(message: ChatMessageEntity, pinned: Boolean) {
        if (message.serverId == null) return
        repo.setPinned(message.serverId, pinned)
    }

    /** Toggles the starred state of a message. */
    fun setStarred(message: ChatMessageEntity, starred: Boolean) {
        if (message.serverId == null) return
        repo.setStarred(message.serverId, starred)
    }

    /**
     * Adds a reaction to a message.
     */
    fun addReaction(serverId: Long, emoji: String) {
        repo.addReaction(serverId, emoji)
    }

    /**
     * Removes the user's reaction (or the given emoji) from a message.
     */
    fun removeReaction(serverId: Long, emoji: String) {
        repo.removeReaction(serverId, emoji)
    }

    /**
     * Marks a view-once message as opened so the media is never shown again.
     */
    fun markViewOnceOpened(message: ChatMessageEntity) {
        if (message.serverId == null) return
        repo.markViewOnceOpened(message.serverId)
        // Tell the sender it was viewed so their bubble changes to "Opened".
        repo.markViewOnceRead(message.serverId)
    }
}
