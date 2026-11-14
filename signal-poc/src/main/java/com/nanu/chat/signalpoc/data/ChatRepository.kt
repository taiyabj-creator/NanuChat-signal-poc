package com.nanu.chat.signalpoc.data

import android.util.Log
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.net.B64
import com.nanu.chat.signalpoc.net.Peer
import com.nanu.chat.signalpoc.net.WsClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/**
 * Single owner of the sync loop shared by the conversation list and the chat
 * screen: one WebSocket per signed-in user, one REST catch-up, one Room cache.
 *
 * Both screens observe [messages] straight from SQLCipher, so a message that
 * arrives on the socket (or during a REST sync) updates the list and the open
 * conversation without any cross-screen plumbing.
 */
class ChatRepository(private val container: AppContainer) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val api get() = container.api
    private val dao get() = container.chatDb.messageDao()
    private val signal get() = container.signal

    private val _peers = MutableStateFlow<List<Peer>>(emptyList())
    val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    private val _peersLoaded = MutableStateFlow(false)
    val peersLoaded: StateFlow<Boolean> = _peersLoaded.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** Whole decrypted history, oldest first. Collected on the IO dispatcher. */
    val messages: Flow<List<ChatMessageEntity>> = flow {
        emitAll(container.chatDb.messageDao().observeAllFlow())
    }.flowOn(Dispatchers.IO)

    // Typing indicator state
    private val _peerTyping = MutableStateFlow<Boolean>(false)
    val peerTyping: StateFlow<Boolean> = _peerTyping.asStateFlow()

    // Presence state for the peer (updated from user_status frames)
    private val _peerPresence = MutableStateFlow<Peer?>(null)
    val peerPresence: StateFlow<Peer?> = _peerPresence.asStateFlow()

    private var typingExpiryJob: Job? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Volatile
    private var ws: WsClient? = null

    @Volatile
    private var started = false

    private var hasConnectedOnce = false

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    /** Idempotent: called by every ViewModel that needs live data. */
    fun start() {
        if (started) return
        started = true
        connectSocket()
        scope.launch {
            refreshPeers()
            // Repair delivery status first (cheap), then pull new messages and
            // finally reconcile delete-for-everyone tombstones.
            syncDeliveryStatus()
            sync()
        }
    }

    fun stop() {
        started = false
        hasConnectedOnce = false
        ws?.stop()
        ws = null
        _connected.value = false
    }

    /** Manual pull-to-refresh equivalent (app bar action, resume, retry). */
    fun refresh() {
        scope.launch {
            refreshPeers()
            syncDeliveryStatus()
            sync()
        }
    }

    // ---------------------------------------------------------------------
    // REST catch-up
    // ---------------------------------------------------------------------

    private suspend fun refreshPeers() {
        try {
            val peers = withContext(Dispatchers.IO) { api.peers() }
            _peers.value = peers
            // Cache names so a background push can say "alice" instead of
            // "User 1" on the lock screen.
            peers.forEach { container.cachePeerName(it.id, it.username) }
            // Seed presence from REST so a fresh connect with an offline peer
            // shows "Last seen ..." instead of the encryption fallback. Live
            // user_status frames overwrite this immediately.
            if (_peerPresence.value == null) {
                peers.firstOrNull()?.let { _peerPresence.value = it }
            }
            _lastError.value = null
        } catch (e: Exception) {
            Log.w(TAG, "peer refresh failed", e)
            _lastError.value = e.message ?: e.javaClass.simpleName
        } finally {
            _peersLoaded.value = true
        }
    }

    /** Fetches every message newer than the newest row we already store. */
    suspend fun sync() {
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                syncInternal()
                // Deletions run after messages so a message sent and deleted
                // while this process was offline is stored first, then marked
                // as a tombstone instead of reappearing as live content.
                syncDeletionsInternal()
            }
        }
    }

    /**
     * Full sweep: re-reads recent history regardless of the local high-water
     * mark, so delivery status that changed while this process was offline is
     * repaired even when no new messages arrived. Runs at process start and on
     * manual refresh.
     */
    suspend fun syncDeliveryStatus() {
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                val page = try {
                    api.listMessages(0, STATUS_SWEEP_LIMIT, latest = true)
                } catch (e: Exception) {
                    Log.w(TAG, "delivery status sweep failed", e)
                    return@withContext
                }
                val ackableIds = mutableListOf<Long>()
                page.messages.forEach { dto ->
                    if (dto.senderId == container.userId()) {
                        if (dto.deliveredAt != null) {
                            dao.markDeliveredByServerIds(listOf(dto.id), dto.deliveredAt)
                        }
                        if (dto.readAt != null) {
                            dao.markReadByServerIds(listOf(dto.id), dto.readAt)
                        }
                        if (dto.deletedAt != null) {
                            dao.markDeletedForEveryone(dto.id, dto.deletedAt)
                        }
                    } else {
                        val stored = storeRemote(
                            dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                            dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                            dto.replyToId, dto.deletedAt
                        )
                        // ACK inbound messages we have locally but the server
                        // hasn't recorded as delivered yet (e.g. the ACK was
                        // lost when the process was killed/frozen).
                        if (stored && dto.senderId != container.userId() && dto.deliveredAt == null) {
                            ackableIds.add(dto.id)
                        }
                    }
                }
                if (ackableIds.isNotEmpty()) {
                    sendDeliveryAcks(ackableIds)
                }
            }
        }
    }

    private fun syncInternal() {
        var after = dao.maxServerId() ?: 0L

        while (true) {
            val page = try {
                api.listMessages(after, PAGE_SIZE)
            } catch (e: Exception) {
                Log.w(TAG, "sync failed after $after", e)
                _lastError.value = e.message ?: e.javaClass.simpleName
                return
            }

            var latest = after
            val ackableIds = mutableListOf<Long>()
            page.messages.forEach { dto ->
                val stored = storeRemote(
                    dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                    dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                    dto.replyToId, dto.deletedAt
                )
                // Only ACK messages addressed to us that are now genuinely
                // persisted locally, and only if the server has not already
                // recorded delivery.
                if (stored && dto.senderId != container.userId() && dto.deliveredAt == null) {
                    ackableIds.add(dto.id)
                }
                if (dto.id > latest) latest = dto.id
            }

            if (ackableIds.isNotEmpty()) {
                sendDeliveryAcks(ackableIds)
            }

            if (!page.hasMore || page.messages.isEmpty()) return
            after = latest
        }
    }

    /**
     * Reconciles delete-for-everyone tombstones that forward sync cannot see,
     * because they belong to message IDs below the local high-water mark.
     */
    private fun syncDeletionsInternal() {
        val since = container.deletionsSyncedAt()
        val page = try {
            api.listDeletions(since)
        } catch (e: Exception) {
            Log.w(TAG, "deletion sync failed since $since", e)
            return
        }
        page.deletions.forEach { deletion ->
            dao.markDeletedForEveryone(deletion.id, deletion.deletedAt)
        }
        // Advance to the server's clock, never backwards, so a skewed device
        // clock cannot make the cursor skip tombstones.
        container.setDeletionsSyncedAt(maxOf(since, page.now))
    }

    /**
     * ACKs messages we have fully processed. Must only be called after the
     * rows are persisted locally, which every caller guarantees.
     */
    private fun sendDeliveryAcks(serverIds: List<Long>) {
        try {
            api.ackDelivered(serverIds)
            synchronized(ackPending) { ackPending.removeAll(serverIds.toSet()) }
        } catch (e: Exception) {
            Log.w(TAG, "delivery ack failed for $serverIds", e)
            // Remember failed ACKs so a later reconnect can retry them.
            synchronized(ackPending) { ackPending.addAll(serverIds) }
        }
    }

    /** Retries ACKs that failed earlier, once a socket/REST path is healthy. */
    private fun retryPendingAcks() {
        val ids = synchronized(ackPending) { ackPending.toList() }
        if (ids.isNotEmpty()) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { api.ackDelivered(ids) }
                    synchronized(ackPending) { ackPending.removeAll(ids.toSet()) }
                } catch (e: Exception) {
                    Log.w(TAG, "ack retry failed for $ids", e)
                }
            }
        }

        val readIds = synchronized(readAckPending) { readAckPending.toList() }
        if (readIds.isNotEmpty() && container.readReceiptsEnabled()) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { api.ackRead(readIds) }
                    synchronized(readAckPending) { readAckPending.removeAll(readIds.toSet()) }
                } catch (e: Exception) {
                    Log.w(TAG, "read ack retry failed for $readIds", e)
                }
            }
        }
    }

    private val ackPending = mutableSetOf<Long>()
    private val readAckPending = mutableSetOf<Long>()

    // ---------------------------------------------------------------------
    // Read receipts
    // ---------------------------------------------------------------------

    /**
     * Called while a conversation is on screen: remembers that its inbound
     * messages were seen and (if the privacy setting allows) tells the server
     * so the sender can render blue ticks. Safe to call repeatedly.
     */
    fun markConversationRead(peerId: Long) {
        scope.launch {
            withContext(Dispatchers.IO) {
                val ids = try {
                    dao.unreadInboundServerIds(peerId)
                } catch (e: Exception) {
                    Log.w(TAG, "read lookup failed for peer $peerId", e)
                    return@withContext
                }
                if (ids.isEmpty()) return@withContext

                dao.markInboundReadByServerIds(ids, System.currentTimeMillis() / 1000)
                if (!container.readReceiptsEnabled()) return@withContext

                try {
                    api.ackRead(ids)
                } catch (e: Exception) {
                    Log.w(TAG, "read ack failed for $ids", e)
                    synchronized(readAckPending) { readAckPending.addAll(ids) }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Sending
    // ---------------------------------------------------------------------

    /** Encrypts, posts and reconciles the optimistic local row. */
    suspend fun send(
        peerId: Long,
        text: String,
        replyToServerId: Long? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val clientId = UUID.randomUUID().toString()
        val rowId = dao.insert(
            ChatMessageEntity(
                serverId = null,
                clientId = clientId,
                peerId = peerId,
                body = text,
                outgoing = true,
                timestamp = System.currentTimeMillis() / 1000,
                status = STATUS_PENDING,
                replyToServerId = replyToServerId
            )
        )

        try {
            val ciphertext = signal.encrypt(peerId, text, api)
            val sent = api.sendMessage(peerId, B64.encode(ciphertext), clientId, replyToServerId)
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        }
    }

    // ---------------------------------------------------------------------
    // Typing indicator
    // ---------------------------------------------------------------------

    @Volatile
    private var typingJob: Job? = null

    /**
     * Starts (or restarts) the typing indicator loop for [peerId]. The frame
     * is sent immediately and then refreshed every 5 s so a dropped reconnect
     * cannot leave the peer's indicator running: it expires after ~6 s.
     */
    fun startTyping(peerId: Long) {
        typingJob?.cancel()
        typingJob = scope.launch {
            sendTypingFrame(peerId, true)
            while (true) {
                delay(5_000)
                sendTypingFrame(peerId, true)
            }
        }
    }

    /** Stops the typing indicator for [peerId]. Safe to call repeatedly. */
    fun stopTyping(peerId: Long) {
        typingJob?.cancel()
        typingJob = null
        scope.launch { sendTypingFrame(peerId, false) }
    }

    private suspend fun sendTypingFrame(peerId: Long, typing: Boolean) {
        try {
            ws?.send(
                "typing",
                JSONObject()
                    .put("recipient_id", peerId)
                    .put("typing", typing)
            )
        } catch (e: Exception) {
            Log.w(TAG, "send typing failed", e)
        }
    }

    // ---------------------------------------------------------------------
    // Deletion
    // ---------------------------------------------------------------------

    /**
     * "Delete for me": hides one row on this device only. The row stays as a
     * tombstone so a later sync cannot resurrect the message.
     */
    fun deleteLocally(rowId: Long) {
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    dao.markDeletedLocally(rowId)
                } catch (e: Exception) {
                    Log.w(TAG, "local delete failed for row $rowId", e)
                }
            }
        }
    }

    /**
     * "Delete for everyone": the sender removes the message for both sides.
     * The server is idempotent and returns the preserved tombstone timestamp.
     */
    fun deleteForEveryone(serverId: Long) {
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val deletedAt = api.deleteMessage(serverId)
                    dao.markDeletedForEveryone(serverId, deletedAt)
                } catch (e: Exception) {
                    Log.w(TAG, "delete for everyone failed for $serverId", e)
                    _lastError.value = e.message ?: e.javaClass.simpleName
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // WebSocket
    // ---------------------------------------------------------------------

    /**
     * Application-level heartbeat. The server expires presence for sockets
     * that have sent no *frame* for 90 s, and protocol-level pings are handled
     * inside the WebSocket stack, so an idle client would be reaped. This
     * keeps a healthy idle connection alive without affecting presence.
     */
    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (true) {
                delay(HEARTBEAT_INTERVAL_MS)
                try {
                    ws?.send("ping", JSONObject().put("ts", System.currentTimeMillis()))
                } catch (e: Exception) {
                    Log.w(TAG, "heartbeat failed", e)
                    return@launch
                }
            }
        }
    }

    private fun connectSocket() {
        ws?.stop()
        val client = WsClient(
            api.baseUrl,
            { api.accessToken },
            object : WsClient.Listener {
                override fun onOpen() {
                    _connected.value = true
                    startHeartbeat()
                    // A reconnect may have missed pushes while the process was
                    // frozen; catch up over REST before trusting the socket.
                    if (hasConnectedOnce) {
                        scope.launch {
                            // A message_delivered/message_read frame lost while
                            // the socket was down cannot be recovered by the
                            // incremental message sync: those rows are already
                            // stored, so repair their status explicitly.
                            syncDeliveryStatus()
                            sync()
                        }
                    }
                    hasConnectedOnce = true
                    // A missed message_delivered frame is recovered by the
                    // delivered_at values sync reads back.
                    retryPendingAcks()
                }

                override fun onFrame(type: String, payload: JSONObject) {
                    when (type) {
                        "new_message" -> scope.launch { storePushed(payload) }
                        "message_delivered" -> scope.launch { applyDelivered(payload) }
                        "message_read" -> scope.launch { applyRead(payload) }
                        "message_deleted" -> scope.launch { applyDeleted(payload) }
                        "typing" -> {
                            val typing = payload.optBoolean("typing", false)
                            applyPeerTyping(typing)
                        }
                        "user_status" -> {
                            val userId = payload.optLong("user_id", 0L)
                            if (userId == container.userId()) return@onFrame
                            val online = payload.optBoolean("online", false)
                            val lastSeenAt = if (payload.isNull("last_seen_at")) null else payload.optLong("last_seen_at").takeIf { it > 0L }
                            val presenceVisible = payload.optBoolean("presence_visible", true)
                            val known = _peerPresence.value
                            _peerPresence.value = Peer(
                                id = userId,
                                // user_status carries no name; keep the one we
                                // already learned from REST.
                                username = known?.takeIf { it.id == userId }?.username.orEmpty(),
                                online = online,
                                lastSeenAt = lastSeenAt,
                                presenceVisible = presenceVisible
                            )
                        }
                        "error" -> _lastError.value = payload.optString("message")
                        else -> Unit
                    }
                }

                override fun onClosed() {
                    _connected.value = false
                    heartbeatJob?.cancel()
                    heartbeatJob = null
                    // Transient peer state is stale as soon as our socket drops:
                    // typing never repeats, and presence must be re-learned.
                    clearTransientPeerState()
                }
            },
            onUnauthorized = { api.refreshAccessToken() }
        )
        ws = client
        client.start()
    }

    // ---------------------------------------------------------------------
    // Presence
    // ---------------------------------------------------------------------

    /**
     * Applies a peer typing state. A server restart or a killed sender cannot
     * send `typing: false`, so the indicator auto-expires locally.
     */
    private fun applyPeerTyping(typing: Boolean) {
        typingExpiryJob?.cancel()
        _peerTyping.value = typing
        if (!typing) return
        typingExpiryJob = scope.launch {
            delay(TYPING_TIMEOUT_MS)
            _peerTyping.value = false
        }
    }

    /** Drops every transient peer state after a socket drop. */
    private fun clearTransientPeerState() {
        _peerTyping.value = false
        typingExpiryJob?.cancel()
        typingExpiryJob = null
        _peerPresence.value = null
    }

    private suspend fun storePushed(payload: JSONObject) = withContext(Dispatchers.IO) {
        val serverId = payload.optLong("id")
        val sender = payload.optLong("sender_id")
        val ciphertext = payload.optString("ciphertext")
        if (serverId == 0L || sender == 0L || ciphertext.isEmpty()) return@withContext
        // Our own sends are relayed back to the sender's socket; the optimistic
        // row is already stored and reconciling it here would decrypt with the
        // wrong session.
        if (sender == container.userId()) return@withContext
        if (dao.existsByServerId(serverId)) {
            // Already stored but possibly never ACKed (e.g. a failed ACK while
            // the app was frozen). Acknowledge now that we are processing it.
            if (!ackPending.contains(serverId)) sendDeliveryAcks(listOf(serverId))
            return@withContext
        }

        try {
            val text = signal.decrypt(sender, B64.decode(ciphertext)) ?: run {
                Log.w(TAG, "push decrypt returned null for $serverId; not ACKing")
                return@withContext
            }
            dao.insert(
                ChatMessageEntity(
                    serverId = serverId,
                    clientId = payload.optString("client_message_id"),
                    peerId = sender,
                    body = text,
                    outgoing = false,
                    timestamp = payload.optLong("timestamp", System.currentTimeMillis() / 1000),
                    status = STATUS_DELIVERED,
                    replyToServerId = if (payload.isNull("reply_to_id")) {
                        null
                    } else {
                        payload.optLong("reply_to_id").takeIf { it > 0L }
                    }
                )
            )
            // Only now that the row is durable do we acknowledge receipt.
            sendDeliveryAcks(listOf(serverId))
        } catch (e: Exception) {
            Log.w(TAG, "push decrypt failed for $serverId", e)
        }
    }

    /** Applies a message_delivered frame to the sender's own stored rows. */
    private suspend fun applyDelivered(payload: JSONObject) = withContext(Dispatchers.IO) {
        val array = payload.optJSONArray("message_ids") ?: return@withContext
        val ids = (0 until array.length()).mapNotNull { index ->
            array.optLong(index, 0L).takeIf { it > 0L }
        }
        if (ids.isEmpty()) return@withContext
        dao.markDeliveredByServerIds(ids, payload.optLong("delivered_at", System.currentTimeMillis() / 1000))
    }

    /** Applies a message_read frame to the sender's own stored rows. */
    private suspend fun applyRead(payload: JSONObject) = withContext(Dispatchers.IO) {
        val array = payload.optJSONArray("message_ids") ?: return@withContext
        val ids = (0 until array.length()).mapNotNull { index ->
            array.optLong(index, 0L).takeIf { it > 0L }
        }
        if (ids.isEmpty()) return@withContext
        dao.markReadByServerIds(ids, payload.optLong("read_at", System.currentTimeMillis() / 1000))
    }

    /**
     * Applies a message_deleted frame. This covers an online recipient; an
     * offline one repairs the same tombstone through GET /messages/deletions.
     */
    private suspend fun applyDeleted(payload: JSONObject) = withContext(Dispatchers.IO) {
        val array = payload.optJSONArray("message_ids") ?: return@withContext
        val ids = (0 until array.length()).mapNotNull { index ->
            array.optLong(index, 0L).takeIf { it > 0L }
        }
        if (ids.isEmpty()) return@withContext
        val deletedAt = payload.optLong("deleted_at", System.currentTimeMillis() / 1000)
        ids.forEach { dao.markDeletedForEveryone(it, deletedAt) }
    }

    // ---------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------

    /**
     * Persists one message fetched over REST. Returns true when the ciphertext
     * is now stored locally (either newly decrypted, or already present), and
     * false when it could not be decrypted — callers must not ACK a false.
     */
    private fun storeRemote(
        serverId: Long,
        senderId: Long,
        recipientId: Long,
        ciphertext: String,
        clientMessageId: String,
        timestamp: Long,
        deliveredAt: Long? = null,
        readAt: Long? = null,
        replyToId: Long? = null,
        deletedAt: Long? = null
    ): Boolean {
        val outgoing = senderId == container.userId()

        if (dao.existsByServerId(serverId)) {
            // Row known — repair state that changed while this process was dead
            // or disconnected (WS frames are missed in that window).
            if (deletedAt != null) {
                dao.markDeletedForEveryone(serverId, deletedAt)
            }
            if (replyToId != null) {
                dao.setReplyToIfNull(serverId, replyToId)
            }
            if (outgoing) {
                if (deliveredAt != null) {
                    dao.markDeliveredByServerIds(listOf(serverId), deliveredAt)
                }
                if (readAt != null) {
                    dao.markReadByServerIds(listOf(serverId), readAt)
                }
            }
            return true
        }

        // A tombstone for a message this device never received has nothing to
        // show; inserting it would invent a placeholder for unseen content.
        if (deletedAt != null) return false

        val peerId = if (outgoing) recipientId else senderId

        val text = try {
            signal.decrypt(peerId, B64.decode(ciphertext))
        } catch (e: Exception) {
            Log.e(TAG, "sync decrypt failed for $serverId", e)
            null
        }

        // A null result means the session already consumed this ciphertext
        // (duplicate delivery). Nothing to show, so do not invent a row.
        if (text == null) return false

        dao.insert(
            ChatMessageEntity(
                serverId = serverId,
                clientId = clientMessageId,
                peerId = peerId,
                body = text,
                outgoing = outgoing,
                timestamp = timestamp,
                status = if (outgoing) STATUS_SENT else STATUS_DELIVERED,
                deliveredAt = if (outgoing) deliveredAt else null,
                readAt = if (outgoing) readAt else null,
                replyToServerId = replyToId
            )
        )
        return true
    }

    companion object {
        private const val TAG = "ChatRepository"
        private const val PAGE_SIZE = 100

        /**
         * How many recent messages the delivery-status sweep re-reads. Small
         * enough to stay cheap; enough to cover realistic offline gaps.
         */
        private const val STATUS_SWEEP_LIMIT = 50

        /**
         * A typing indicator is refreshed by the sender every 5 s. If the
         * refresh stops (sender killed the app, network died), the indicator
         * must disappear on its own.
         */
        private const val TYPING_TIMEOUT_MS = 8_000L

        /** Must stay well under the server's 90 s stale-presence window. */
        private const val HEARTBEAT_INTERVAL_MS = 30_000L

        const val STATUS_PENDING = "pending"
        const val STATUS_SENT = "sent"
        const val STATUS_DELIVERED = "delivered"
        const val STATUS_FAILED = "failed"
    }
}
