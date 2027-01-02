package com.nanu.chat.signalpoc.data

import android.util.Log
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.net.ApiException
import com.nanu.chat.signalpoc.net.B64
import com.nanu.chat.signalpoc.net.HistoryEnvelope
import com.nanu.chat.signalpoc.net.OutgoingEnvelope
import com.nanu.chat.signalpoc.net.Peer
import com.nanu.chat.signalpoc.net.WsClient
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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
    private val backfillMutex = Mutex()
    private val readMutex = Mutex()
    private val readPrefsLock = Any()
    private val retryMutex = Mutex()
    private val inFlightSendRows = java.util.concurrent.ConcurrentHashMap<Long, Boolean>()

    /**
     * Outcome of one decrypt-and-store attempt. [DECRYPT_FAILED] means the
     * ciphertext could not be decrypted with the current session; the caller
     * should report the message for envelope repair instead of retrying it
     * forever or losing it silently.
     */
    private enum class StoreOutcome { STORED, SKIPPED, DECRYPT_FAILED }

    /**
     * Crash-safe queue of message IDs whose envelope for this installation
     * failed to decrypt and need fresh history envelopes from a sibling.
     * Persisted in private SharedPreferences so process death cannot lose a
     * pending repair. An ID is only removed after the server accepted the
     * invalidation batch.
     */
    private val repairQueue = EnvelopeRepairQueue(
        storage = container.envelopeRepairStorage(),
        batchSize = ENVELOPE_REPAIR_BATCH
    )
    private val repairFlushLock = Any()
    private var repairFlushRunning = false
    private var repairFlushRequested = false

    @Volatile
    private var retryJob: Job? = null

    private val api get() = container.api
    private val dao get() = container.chatDb.messageDao()
    private val signal get() = container.signal

    init {
        // One-time scrub: older builds copied view-once photos into the public
        // gallery folder, which defeats "view once" entirely. New downloads are
        // never written there (see loadAttachment).
        scope.launch {
            runCatching {
                val prefs = container.prefs
                if (prefs.getBoolean("view_once_gallery_purged", false)) return@launch
                val ids = dao.viewOnceAttachmentIds()
                ReceivedMedia.purgeViewOnce(container.context, ids)
                prefs.edit().putBoolean("view_once_gallery_purged", true).apply()
            }.onFailure { Log.w(TAG, "view-once gallery purge failed", it) }
        }
    }

    // Seed the peer list from the last successful refresh so the conversation
    // list renders immediately on a cold offline start instead of sitting on
    // the spinner. A network refresh overwrites this as soon as it lands.
    private val _peers = MutableStateFlow(
        if (container.hasSession()) container.cachedPeers() else emptyList()
    )
    val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    private val _peersLoaded = MutableStateFlow(_peers.value.isNotEmpty())
    val peersLoaded: StateFlow<Boolean> = _peersLoaded.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** Whole decrypted history, oldest first. Collected on the IO dispatcher. */
    val messages: Flow<List<ChatMessageEntity>> = flow {
        emitAll(container.chatDb.messageDao().observeAllFlow())
    }.flowOn(Dispatchers.IO)

    /**
     * One peer's history, skipping rows hidden on this device ("clear chat").
     * The tombstones stay in the table so sync cannot resurrect them.
     */
    fun observeVisibleForPeer(peerId: Long): Flow<List<ChatMessageEntity>> = flow {
        emitAll(container.chatDb.messageDao().observeVisibleForPeer(peerId))
    }.flowOn(Dispatchers.IO)

    // Typing indicator state, keyed by the user who is typing. With more than
    // two accounts on a server a frame can describe anyone, so the chat screen
    // must only react when the sender is its own peer.
    private val _typingPeer = MutableStateFlow<Long?>(null)
    val typingPeer: StateFlow<Long?> = _typingPeer.asStateFlow()

    // Presence keyed by the user it describes. Keeping the map instead of a
    // single "peer" slot stops one account's online frame from painting another
    // account's header.
    private val _presenceByUser = MutableStateFlow<Map<Long, Peer>>(emptyMap())
    val presenceByUser: StateFlow<Map<Long, Peer>> = _presenceByUser.asStateFlow()

    /**
     * When the last live status frame for each user arrived (epoch seconds).
     * A REST peer snapshot is only allowed to overwrite a user whose entry is
     * older than the snapshot, so a fresh frame always wins and a stale
     * "online" cannot survive a missed offline frame.
     */
    private val presenceFrameAt = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    private var typingExpiryJob: Job? = null

    @Volatile
    private var heartbeatJob: Job? = null

    @Volatile
    private var ws: WsClient? = null

    @Volatile
    private var started = false

    private var hasConnectedOnce = false

    /** Last time each peer's identity was checked against the server. */
    private val identityCheckedAt = mutableMapOf<Long, Long>()

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    /** Idempotent: called by every ViewModel that needs live data. */
    fun start() {
        if (started) return
        started = true
        connectSocket()
        launchCatchUp()
        startRetryLoop()
    }

    fun stop() {
        started = false
        hasConnectedOnce = false
        retryJob?.cancel()
        retryJob = null
        // Never leave a conversation announcing "typing" once the socket is
        // gone; the peer's indicator would otherwise resume on reconnect.
        stopAllTyping()
        ws?.stop()
        ws = null
        _connected.value = false
        clearTransientPeerState()
    }

    /**
     * Manual pull-to-refresh equivalent (app bar action, resume, retry).
     *
     * Coalesced with the cold-start catch-up: opening a chat fires both
     * [start] (from the ViewModel init) and [refresh] (from the first resume),
     * and running the same round trips twice made a message that arrived while
     * the process was dead appear late. A refresh requested while a catch-up
     * is already in flight is a no-op — that catch-up is about to store the
     * same data anyway.
     */
    fun refresh() {
        launchCatchUp()
    }

    @Volatile
    private var catchUpRunning = false

    @Volatile
    private var lastCatchUpFinishedAt = 0L

    /**
     * Starts the catch-up as early as the process does, before any screen has
     * composed. On a cold start from a notification this overlaps the network
     * round trip with UI startup, so the conversation is already populated.
     */
    fun prewarm() {
        launchCatchUp()
    }

    /**
     * Single catch-up pipeline shared by start and refresh.
     *
     * The message pull runs first and on its own, because it is the only step
     * that makes a just-received message visible. Peer names/presence and the
     * delivery-status sweep follow or run alongside, so a slow identity probe
     * can no longer delay the conversation content.
     */
    private fun launchCatchUp() {
        if (catchUpRunning) return
        // A cold start fires prewarm (process), start (ViewModel) and refresh
        // (first resume) back to back. Coalesce that burst into a single
        // pipeline instead of repeating the same round trips three times.
        if (System.currentTimeMillis() - lastCatchUpFinishedAt < COLD_START_WINDOW_MS) return
        catchUpRunning = true
        scope.launch {
            try {
                // Replay any read receipts that failed or were interrupted by
                // process death before the fresh sync pulls status.
                launch { retryPendingAcks() }
                // Resend any messages that failed while the server or network
                // was unavailable.
                launch { retryFailedMessages() }
                // Names, presence and session reconciliation are independent of
                // the message fetch; run them concurrently with it.
                launch { refreshPeers() }
                // Refresh this installation's device model for Linked devices.
                launch {
                    runCatching { withContext(Dispatchers.IO) { api.updateDeviceName() } }
                }
                // Ask linked devices to backfill history for this installation
                // and backfill any newly linked sibling from our local cache.
                launch { requestHistorySyncAndBackfill() }
                // Retry any undecryptable-envelope reports persisted before
                // process death or a failed network request.
                launch {
                    if (!repairQueue.isEmpty()) {
                        scheduleEnvelopeRepairFlush(immediate = true)
                    }
                }
                // New messages first: usually one small page from the local
                // high-water mark, which is all a cold start needs.
                sync()
                // Then repair delivery/read state that changed while offline.
                syncDeliveryStatus()
                // Pull any history envelopes another own device backfilled for
                // this installation.
                syncHistory()
                // Finally walk older pages to recover historic messages that
                // were skipped before they could be decrypted. The persisted
                // cursor resumes partial passes without rescanning from 0.
                syncHistoricEnvelopes()
            } finally {
                catchUpRunning = false
                lastCatchUpFinishedAt = System.currentTimeMillis()
            }
        }
    }

    /**
     * Stores messages while the process is still handling an FCM push, so the
     * tapped notification opens a conversation that already contains the new
     * message instead of waiting for the cold-start catch-up. Best effort: the
     * normal catch-up still runs (and is idempotent) if this is cancelled.
     */
    suspend fun prefetchOnPush(force: Boolean = false) = withContext(Dispatchers.IO) {
        // The push may have cold-started the process, in which case prewarm()
        // already pulled this message; do not repeat the call. When the caller
        // still cannot find the pushed row it passes force=true so a stale
        // cold-start timestamp can never leave a notification on a placeholder.
        if (!force && System.currentTimeMillis() - lastCatchUpFinishedAt < COLD_START_WINDOW_MS) {
            return@withContext
        }
        syncMutex.withLock { syncInternal() }
    }

    // ---------------------------------------------------------------------
    // REST catch-up
    // ---------------------------------------------------------------------

    private suspend fun refreshPeers() {
        try {
            val peers = withContext(Dispatchers.IO) { api.peers() }
            _peers.value = peers
            // Persist the list so an offline launch can still show chats.
            container.cachePeers(peers)
            // Cache names so a background push can say "alice" instead of
            // "User 1" on the lock screen.
            peers.forEach { container.cachePeerName(it.id, it.username) }

            // A contact who reinstalled has a new identity; a leftover session
            // would keep producing messages their new install cannot read.
            withContext(Dispatchers.IO) { reconcilePeerIdentities(peers) }
            // Seed presence from REST so a fresh connect with an offline peer
            // shows "Last seen ..." instead of the encryption fallback. REST is
            // a full snapshot, so it also corrects a stale "online" left behind
            // by an offline frame that was missed while reconnecting; a live
            // frame that arrived after this fetch still wins.
            val snapshotAt = System.currentTimeMillis() / 1000
            _presenceByUser.update { known ->
                peers.fold(known) { acc, peer ->
                    val frameAt = presenceFrameAt[peer.id] ?: 0L
                    if (frameAt >= snapshotAt) acc else acc + (peer.id to peer)
                }
            }
            _lastError.value = null
        } catch (e: Exception) {
            Log.w(TAG, "peer refresh failed", e)
            _lastError.value = e.message ?: e.javaClass.simpleName
        } finally {
            _peersLoaded.value = true
        }
    }

    /**
     * Drops a local session when the peer's server identity has changed.
     *
     * The identity probe is a cheap lookup that does not consume a one-time
     * prekey, and it runs at most once per [IDENTITY_CHECK_TTL_MS] per peer so
     * a resume does not spam the server. When the identity differs, deleting
     * the session makes the next [SignalManager.encrypt] fetch a fresh bundle
     * and send a PreKeySignalMessage — which both sides can read.
     */
    private suspend fun reconcilePeerIdentities(peers: List<Peer>) {
        val now = System.currentTimeMillis()
        // Own linked devices are reconciled first: a sibling that was re-linked
        // with a new Signal identity keeps the same device ID, so stale
        // sessions to it make every own-device sync envelope undecryptable.
        val selfId = container.userId()
        if (selfId > 0L) {
            val checkedAt = identityCheckedAt[selfId] ?: 0L
            if (now - checkedAt >= IDENTITY_CHECK_TTL_MS) {
                val identities = runCatching { api.fetchIdentities(selfId) }.getOrNull()
                if (identities != null) {
                    identityCheckedAt[selfId] = now
                    val ownDeviceId = container.deviceId()
                    for (identity in identities) {
                        if (identity.deviceId == ownDeviceId || identity.signalDeviceId <= 0) continue
                        if (signal.reconcilePeerIdentity(selfId, identity.signalDeviceId, identity.identityKey)) {
                            Log.i(TAG, "own device ${identity.signalDeviceId} identity changed; re-pinned and dropped stale session")
                        }
                    }
                }
            }
        }
        for (peer in peers) {
            if (peer.id == selfId) continue
            val checkedAt = identityCheckedAt[peer.id] ?: 0L
            if (now - checkedAt < IDENTITY_CHECK_TTL_MS) continue

            val identities = runCatching { api.fetchIdentities(peer.id) }.getOrNull() ?: continue
            identityCheckedAt[peer.id] = now

            for (identity in identities) {
                if (identity.signalDeviceId <= 0) continue
                if (signal.reconcilePeerIdentity(peer.id, identity.signalDeviceId, identity.identityKey)) {
                    Log.i(TAG, "peer ${peer.id} device ${identity.signalDeviceId} identity changed; re-pinned and dropped stale session")
                }
            }
        }
    }

    /**
     * Re-reads the authenticated server identity directory for [peerId] after
     * libsignal rejected a changed key, explicitly re-pins legitimate changes
     * (peer reinstall / sibling re-link) and retries the recent delivery sweep.
     */
    private fun scheduleIdentityRefresh(peerId: Long) {
        if (peerId <= 0L) return
        scope.launch {
            val identities = runCatching { api.fetchIdentities(peerId) }.getOrNull() ?: return@launch
            identityCheckedAt[peerId] = System.currentTimeMillis()
            var changed = false
            val ownDeviceId = container.deviceId()
            for (identity in identities) {
                if (identity.signalDeviceId <= 0) continue
                if (peerId == container.userId() && identity.deviceId == ownDeviceId) continue
                if (signal.reconcilePeerIdentity(peerId, identity.signalDeviceId, identity.identityKey)) {
                    changed = true
                    Log.i(TAG, "reconciled changed identity for $peerId/${identity.signalDeviceId}")
                }
            }
            if (changed) {
                // Re-run the recent sweep and a historic pass so messages that
                // failed under the old pinned identity are retried now.
                container.setHistoricSweepCompletedAt(0L)
                runCatching { syncDeliveryStatus() }
                runCatching { syncHistoricEnvelopes() }
            }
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
                // Pins are shared state: reconcile the full set so pins made
                // or cleared on another device while offline are applied.
                syncPinsInternal()
            }
        }
    }

    /**
     * Reconciles shared pins against GET /messages/pins. Real-time pin frames
     * are missed while offline, so this clears local pins the server no longer
     * has and applies pins made by the peer or on another linked device.
     */
    suspend fun syncPins() {
        syncMutex.withLock {
            withContext(Dispatchers.IO) { syncPinsInternal() }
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
                        // Own-device copies (sent from a sibling installation)
                        // may have been skipped earlier when the session with
                        // that sibling was stale. Retry them here; a decrypt
                        // failure queues fresh-envelope repair. Only messages
                        // that actually carry an envelope for this device are
                        // eligible (base ciphertext is for the peer's device).
                        if (dto.hasEnvelope && dto.deletedAt == null && !dao.existsByServerId(dto.id)) {
                            storeRemote(
                                dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                                dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                                dto.replyToId, dto.deletedAt, dto.attachmentId, dto.reactions,
                                authoritativeReactions = true,
                                pinned = dto.pinned,
                                pinnedAt = dto.pinnedAt,
                                authoritativePins = true,
                                senderSignalDeviceId = dto.senderSignalDeviceId,
                                isHistory = dto.isHistory
                            )
                        }
                    } else {
                        val stored = storeRemote(
                            dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                            dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                            dto.replyToId, dto.deletedAt, dto.attachmentId, dto.reactions,
                            authoritativeReactions = true,
                            pinned = dto.pinned,
                            pinnedAt = dto.pinnedAt,
                            authoritativePins = true,
                            senderSignalDeviceId = dto.senderSignalDeviceId,
                            isHistory = dto.isHistory
                        )
                        // ACK inbound messages we have locally but the server
                        // hasn't recorded as delivered yet (e.g. the ACK was
                        // lost when the process was killed/frozen).
                        if (stored == StoreOutcome.STORED && dto.senderId != container.userId() &&
                            dto.deliveredAt == null && !dto.isHistory
                        ) {
                            ackableIds.add(dto.id)
                        }
                    }
                    // Always advance for every message so the sweep makes progress.
                }
                if (ackableIds.isNotEmpty()) {
                    sendDeliveryAcks(ackableIds)
                }
            }
        }
    }

    private fun syncInternal() {
        // Start from whichever is further ahead: the newest stored row, or the
        // persisted cursor that also accounts for messages we had to skip.
        val selfId = container.userId()
        var after = maxOf(dao.maxServerId() ?: 0L, container.syncCursor())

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
                // An own-account message with no envelope for this installation
                // only carries the peer's base ciphertext. Do not try to
                // decrypt it as ourselves or queue an endless repair; a sibling
                // backfills it when this device links.
                val ownCopyWithoutEnvelope = dto.senderId == selfId && !dto.hasEnvelope &&
                    !dto.isHistory && !dao.existsByServerId(dto.id)
                val stored = if (ownCopyWithoutEnvelope) {
                    StoreOutcome.SKIPPED
                } else {
                    storeRemote(
                        dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                        dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                        dto.replyToId, dto.deletedAt, dto.attachmentId, dto.reactions,
                        authoritativeReactions = true,
                        pinned = dto.pinned,
                        pinnedAt = dto.pinnedAt,
                        authoritativePins = true,
                        senderSignalDeviceId = dto.senderSignalDeviceId,
                        isHistory = dto.isHistory
                    )
                }
                // Only ACK messages addressed to us that are now genuinely
                // persisted locally, and only if the server has not already
                // recorded delivery. Backfilled history is already read.
                if (stored == StoreOutcome.STORED && dto.senderId != selfId &&
                    dto.deliveredAt == null && !dto.isHistory
                ) {
                    ackableIds.add(dto.id)
                }
                // Always advance the cursor even for undecryptable messages so
                // the sync loop makes progress.
                if (dto.id > latest) latest = dto.id
            }

            if (ackableIds.isNotEmpty()) {
                sendDeliveryAcks(ackableIds)
            }

            if (latest > after) {
                // Persist before the next page/return: an undecryptable message
                // is never stored, so the DB high-water mark alone would keep
                // re-fetching it forever.
                container.setSyncCursor(latest)
                after = latest
            }

            if (!page.hasMore || page.messages.isEmpty()) return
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
     * Applies the server's authoritative set of pins to local rows. Rows the
     * server no longer lists are unpinned; server pins update matching rows
     * (an UPDATE on a message this device has not stored yet is a no-op and
     * will be hydrated when the message itself arrives).
     */
    private suspend fun syncPinsInternal() {
        val pins = try {
            api.listPins()
        } catch (e: Exception) {
            Log.w(TAG, "pin sync failed", e)
            return
        }
        val serverPins = pins.associate { it.messageId to it.pinnedAt }
        dao.pinnedServerIds().forEach { id ->
            if (id !in serverPins) dao.setPinned(id, false, 0L)
        }
        serverPins.forEach { (id, pinnedAtSeconds) ->
            dao.setPinned(id, true, pinnedAtSeconds * 1000L)
        }
    }

    /**
     * Pulls history envelopes that another own installation backfilled for this
     * newly linked device. Only rows flagged `is_history` are stored here; live
     * messages keep flowing through the normal sync path.
     */
    suspend fun syncHistory(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force &&
            System.currentTimeMillis() - container.historySweptAt() < HISTORY_SWEEP_COOLDOWN_MS
        ) {
            return@withContext
        }
        syncMutex.withLock {
            var after = 0L
            var pages = 0
            while (pages < MAX_HISTORY_PAGES) {
                pages++
                val page = try {
                    api.listMessages(after, PAGE_SIZE, historyOnly = true)
                } catch (e: Exception) {
                    Log.w(TAG, "history sync failed after $after", e)
                    return@withLock
                }
                var latest = after
                page.messages.forEach { dto ->
                    if (dto.isHistory) {
                        storeRemote(
                            serverId = dto.id,
                            senderId = dto.senderId,
                            recipientId = dto.recipientId,
                            ciphertext = dto.ciphertext,
                            clientMessageId = dto.clientMessageId,
                            timestamp = dto.timestamp,
                            deliveredAt = dto.deliveredAt,
                            readAt = dto.readAt,
                            replyToId = dto.replyToId,
                            deletedAt = dto.deletedAt,
                            attachmentId = dto.attachmentId,
                            reactions = dto.reactions,
                            authoritativeReactions = true,
                            pinned = dto.pinned,
                            pinnedAt = dto.pinnedAt,
                            authoritativePins = true,
                            senderSignalDeviceId = dto.senderSignalDeviceId,
                            isHistory = true
                        )
                    }
                    if (dto.id > latest) latest = dto.id
                }
                if (!page.hasMore || page.messages.isEmpty() || latest <= after) break
                after = latest
            }
            container.setHistorySweptAt(System.currentTimeMillis())
        }
    }

    /**
     * Walks older server pages with a persisted cursor and retries the
     * decrypt-and-store path for messages that are still missing locally.
     * Delivery/status sweeps only cover the newest page, so a message that
     * failed decryption outside that window used to stay invisible forever.
     * Cursor is reset to 0 once the end is reached; a cooldown prevents a full
     * rescan on every resume. Bounded pages per pass avoid blocking catch-up.
     */
    private suspend fun syncHistoricEnvelopes() {
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                val selfId = container.userId()
                if (!HistoricSweepPolicy.shouldRun(
                        cursor = container.historicSweepCursor(),
                        lastCompletedAt = container.historicSweepCompletedAt(),
                        now = System.currentTimeMillis(),
                        cooldownMs = HISTORIC_SWEEP_COOLDOWN_MS
                    )
                ) {
                    return@withContext
                }
                var after = container.historicSweepCursor()
                var pages = 0
                while (pages < MAX_HISTORIC_SWEEP_PAGES) {
                    pages++
                    val page = try {
                        api.listMessages(after, PAGE_SIZE)
                    } catch (e: Exception) {
                        Log.w(TAG, "historic sweep failed after $after", e)
                        return@withContext
                    }
                    if (page.messages.isEmpty()) {
                        container.setHistoricSweepCursor(0L)
                        container.setHistoricSweepCompletedAt(System.currentTimeMillis())
                        return@withContext
                    }
                    val previous = after
                    val ackableIds = mutableListOf<Long>()
                    for (dto in page.messages) {
                        if (!HistoricSweepPolicy.needsRecoveryAttempt(
                                deletedAt = dto.deletedAt,
                                senderId = dto.senderId,
                                userId = selfId,
                                hasEnvelope = dto.hasEnvelope,
                                existsLocally = dao.existsByServerId(dto.id)
                            )
                        ) {
                            continue
                        }
                        val stored = storeRemote(
                            dto.id, dto.senderId, dto.recipientId, dto.ciphertext,
                            dto.clientMessageId, dto.timestamp, dto.deliveredAt, dto.readAt,
                            dto.replyToId, dto.deletedAt, dto.attachmentId, dto.reactions,
                            authoritativeReactions = true,
                            pinned = dto.pinned,
                            pinnedAt = dto.pinnedAt,
                            authoritativePins = true,
                            senderSignalDeviceId = dto.senderSignalDeviceId,
                            isHistory = dto.isHistory
                        )
                        if (stored == StoreOutcome.STORED && dto.senderId != selfId &&
                            dto.deliveredAt == null && !dto.isHistory
                        ) {
                            ackableIds.add(dto.id)
                        }
                    }
                    if (ackableIds.isNotEmpty()) sendDeliveryAcks(ackableIds)
                    val next = HistoricSweepPolicy.nextCursor(after, page.messages.map { it.id })
                    if (next > after) {
                        after = next
                        container.setHistoricSweepCursor(after)
                    }
                    if (!page.hasMore) {
                        container.setHistoricSweepCursor(0L)
                        container.setHistoricSweepCompletedAt(System.currentTimeMillis())
                        return@withContext
                    }
                    if (after <= previous) return@withContext
                }
            }
        }
    }

    /**
     * Asks the account's other linked devices to backfill history for this
     * installation, then backfills any sibling that lacks envelopes from our
     * local plaintext cache.
     */
    private suspend fun requestHistorySyncAndBackfill() = withContext(Dispatchers.IO) {
        runCatching { api.requestHistorySync() }
            .onFailure { Log.w(TAG, "history sync request failed", it) }
        backfillHistoryForLinkedDevices()
    }

    private suspend fun backfillHistoryForLinkedDevices() = withContext(Dispatchers.IO) {
        val devices = try {
            api.listDevices()
        } catch (e: Exception) {
            Log.w(TAG, "history backfill device list failed", e)
            return@withContext
        }
        val ownDeviceId = container.deviceId()
        for (device in devices) {
            if (device.current || device.deviceId == ownDeviceId) continue
            backfillHistoryForTarget(device.deviceId, device.signalDeviceId)
        }
    }

    /** Backfills history for one sibling device identified by a WS request. */
    private suspend fun backfillHistoryForRequester(
        targetDeviceId: String,
        repairMessageIds: List<Long> = emptyList()
    ) = withContext(Dispatchers.IO) {
        if (targetDeviceId.isBlank() || targetDeviceId == container.deviceId()) return@withContext
        val devices = try {
            api.listDevices()
        } catch (e: Exception) {
            Log.w(TAG, "history request device list failed", e)
            return@withContext
        }
        val target = devices.firstOrNull { it.deviceId == targetDeviceId && !it.current }
            ?: return@withContext
        if (repairMessageIds.isNotEmpty()) {
            repairHistoryEnvelopesForTarget(target.deviceId, target.signalDeviceId, repairMessageIds)
        } else {
            backfillHistoryForTarget(target.deviceId, target.signalDeviceId)
        }
    }

    /**
     * Re-encrypts fresh history envelopes for specific messages the target
     * installation could not decrypt. Resets the local session to that device
     * first so the first re-uploaded envelope is a PreKey message and both
     * sides replace any stale/out-of-sync session.
     */
    private suspend fun repairHistoryEnvelopesForTarget(
        targetDeviceId: String,
        targetSignalDeviceId: Int,
        messageIds: List<Long>
    ) = withContext(Dispatchers.IO) {
        backfillMutex.withLock {
            val selfId = container.userId()
            val ids = messageIds.distinct().filter { it > 0L }
            if (ids.isEmpty()) return@withLock
            signal.resetSession(selfId, targetSignalDeviceId)
            // Server caps one upload at ENVELOPE_REPAIR_BATCH envelopes, so
            // chunk larger repair requests instead of dropping the remainder.
            for (chunk in ids.chunked(ENVELOPE_REPAIR_BATCH)) {
                val rows = try {
                    dao.findByServerIds(chunk)
                } catch (e: Exception) {
                    Log.w(TAG, "history repair row lookup failed", e)
                    return@withLock
                }
                val byId = rows.asSequence()
                    .filter {
                        it.serverId != null && it.body.isNotEmpty() &&
                            !it.deletedForEveryone && !it.deletedLocally
                    }
                    .associateBy { it.serverId!! }
                val envelopes = ArrayList<HistoryEnvelope>()
                for (id in chunk) {
                    val row = byId[id] ?: continue
                    val ciphertext = try {
                        signal.encryptForDevice(selfId, targetDeviceId, targetSignalDeviceId, row.body, api)
                    } catch (e: Exception) {
                        Log.w(TAG, "history repair encrypt failed for message $id", e)
                        null
                    }
                    if (ciphertext != null) {
                        envelopes.add(HistoryEnvelope(id, B64.encode(ciphertext)))
                    }
                }
                if (envelopes.isEmpty()) continue
                try {
                    api.uploadHistory(targetDeviceId, envelopes)
                } catch (e: Exception) {
                    Log.w(TAG, "history repair upload failed for $targetDeviceId", e)
                    return@withLock
                }
            }
        }
    }

    /**
     * Sweeps messages that still lack an envelope for [targetDeviceId] and
     * encrypts our local plaintext copies for that device. A persisted cursor
     * per target skips IDs this device does not hold locally so siblings can
     * each contribute what they have without looping forever.
     */
    private suspend fun backfillHistoryForTarget(
        targetDeviceId: String,
        targetSignalDeviceId: Int
    ) = withContext(Dispatchers.IO) {
        backfillMutex.withLock {
            val selfId = container.userId()
            // A sibling installation we have not seen before may have been
            // re-linked with a new Signal identity while this device still
            // holds an old session for the same device ID. Drop it so the
            // first backfilled envelope is a fresh PreKey message.
            if (targetDeviceId !in container.knownLinkedDeviceIds()) {
                Log.i(TAG, "new linked device $targetDeviceId; resetting session for a fresh PreKey")
                signal.resetSession(selfId, targetSignalDeviceId)
                container.rememberLinkedDeviceIds(setOf(targetDeviceId))
            }
            var cursor = container.historyBackfillCursor(targetDeviceId)
            var pages = 0
            while (pages < MAX_HISTORY_PAGES) {
                pages++
                val page = try {
                    api.historyNeeded(targetDeviceId, cursor, HISTORY_BACKFILL_PAGE)
                } catch (e: Exception) {
                    Log.w(TAG, "history-needed failed for $targetDeviceId", e)
                    return@withLock
                }
                if (page.messageIds.isEmpty()) break
                val rows = try {
                    dao.findByServerIds(page.messageIds)
                } catch (e: Exception) {
                    Log.w(TAG, "history row lookup failed", e)
                    return@withLock
                }
                val rowsById = rows.mapNotNull { row ->
                    row.serverId?.let { it to row }
                }.toMap()
                val handledIds = mutableSetOf<Long>()
                val skippableIds = mutableSetOf<Long>()
                val envelopes = ArrayList<HistoryEnvelope>()
                for (id in page.messageIds) {
                    val row = rowsById[id]
                    if (row == null) {
                        // The message has not reached this installation's local
                        // cache yet. The cursor policy stops before it so a
                        // later pass retries instead of skipping it forever.
                        continue
                    }
                    val usable = row.body.isNotEmpty() &&
                        !row.deletedForEveryone && !row.deletedLocally
                    if (!usable) {
                        skippableIds.add(id)
                        continue
                    }
                    val ciphertext = try {
                        signal.encryptForDevice(
                            selfId, targetDeviceId, targetSignalDeviceId, row.body, api
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "history encrypt failed for message $id", e)
                        null
                    }
                    if (ciphertext != null) {
                        envelopes.add(HistoryEnvelope(id, B64.encode(ciphertext)))
                        handledIds.add(id)
                    }
                }
                if (envelopes.isNotEmpty()) {
                    try {
                        api.uploadHistory(targetDeviceId, envelopes)
                    } catch (e: Exception) {
                        Log.w(TAG, "history upload failed for $targetDeviceId", e)
                        return@withLock
                    }
                }
                val decision = BackfillCursorPolicy.decide(
                    cursor = cursor,
                    pageIds = page.messageIds,
                    handledIds = handledIds,
                    skippableIds = skippableIds
                )
                if (decision.newCursor != null) {
                    cursor = decision.newCursor
                    container.setHistoryBackfillCursor(targetDeviceId, cursor)
                }
                if (decision.stopPage) break
                if (decision.newCursor == null) break
                if (!page.hasMore) break
            }
        }
    }

    /**
     * Queues a message whose envelope addressed to this installation failed
     * to decrypt. Flushing asks the server to drop the broken envelopes and
     * have a sibling installation re-encrypt fresh ones (history repair), which
     * also gives both sides a clean PreKey session after a re-link.
     */
    private fun queueEnvelopeRepair(serverId: Long) {
        if (serverId <= 0L) return
        repairQueue.add(serverId)
        scheduleEnvelopeRepairFlush()
    }

    /**
     * Runs one repair-drain worker. The queue is persisted, so this worker can
     * safely span batches: every batch is acknowledged only after the server
     * accepted it, a failed batch is retried with backoff, and IDs queued while
     * the worker is running are drained before it exits.
     */
    private fun scheduleEnvelopeRepairFlush(immediate: Boolean = false) {
        synchronized(repairFlushLock) {
            repairFlushRequested = true
            if (repairFlushRunning) return
            repairFlushRunning = true
            scope.launch { runEnvelopeRepairLoop(immediate) }
        }
    }

    private suspend fun runEnvelopeRepairLoop(initialImmediate: Boolean) {
        var waitMs = if (initialImmediate) 0L else ENVELOPE_REPAIR_DEBOUNCE_MS
        var backoffMs = ENVELOPE_REPAIR_RETRY_MS
        try {
            while (true) {
                if (waitMs > 0L) delay(waitMs)
                synchronized(repairFlushLock) { repairFlushRequested = false }
                val ok = flushEnvelopeRepairs()
                if (ok) backoffMs = ENVELOPE_REPAIR_RETRY_MS
                val idle = synchronized(repairFlushLock) {
                    if (!repairFlushRequested && repairQueue.isEmpty()) {
                        repairFlushRunning = false
                        true
                    } else {
                        false
                    }
                }
                if (idle) return
                if (!ok) {
                    waitMs = backoffMs
                    backoffMs = minOf(backoffMs * 2, ENVELOPE_REPAIR_MAX_RETRY_MS)
                } else {
                    waitMs = 0L
                }
            }
        } catch (cancelled: CancellationException) {
            synchronized(repairFlushLock) { repairFlushRunning = false }
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "envelope repair worker stopped unexpectedly", e)
            synchronized(repairFlushLock) { repairFlushRunning = false }
        }
    }

    /** Reports queued undecryptable envelopes and asks siblings to re-upload. */
    private suspend fun flushEnvelopeRepairs(): Boolean {
        val flusher = EnvelopeRepairFlusher(
            queue = repairQueue,
            invalidate = { ids ->
                val invalidated = withContext(Dispatchers.IO) {
                    api.invalidateHistoryEnvelopes(ids)
                }
                // The server notifies the account's other installations with
                // the message IDs so they re-encrypt fresh history envelopes;
                // their upload triggers history_synced and our syncHistory
                // picks them up.
                Log.i(TAG, "reported ${ids.size} undecryptable envelopes (invalidated $invalidated)")
            },
            onFailure = { ids, e ->
                Log.w(TAG, "envelope repair request failed for $ids", e)
            }
        )
        return flusher.flushAll()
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

        val readIds = pendingReadIds()
        if (readIds.isNotEmpty() && container.readReceiptsEnabled()) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    try {
                        sendReadAck(readIds)
                        clearPendingReadIds(readIds)
                    } catch (e: Exception) {
                        Log.w(TAG, "read ack retry failed for $readIds", e)
                    }
                }
            }
        }
    }

    private val ackPending = mutableSetOf<Long>()

    private fun pendingReadIds(): Set<Long> = synchronized(readPrefsLock) {
        container.readAckPending()
    }

    private fun addPendingReadIds(ids: Collection<Long>) = synchronized(readPrefsLock) {
        container.setReadAckPending(container.readAckPending() + ids)
    }

    private fun clearPendingReadIds(ids: Collection<Long>) = synchronized(readPrefsLock) {
        container.setReadAckPending(container.readAckPending() - ids.toSet())
    }

    /** Server caps read receipts at 100 ids per call, so chunk large sweeps. */
    private suspend fun sendReadAck(ids: Collection<Long>) {
        ids.distinct().chunked(100).forEach { chunk -> api.ackRead(chunk) }
    }

    // ---------------------------------------------------------------------
    // Automatic resend of unsent messages
    // ---------------------------------------------------------------------

    /**
     * Periodically drains failed/stale outgoing rows. The server deduplicates
     * on client_message_id, so resending is safe even if an earlier request
     * actually committed but the response was lost.
     */
    private fun startRetryLoop() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            while (true) {
                delay(RETRY_INTERVAL_MS)
                runCatching { retryFailedMessages() }
                    .onFailure { Log.w(TAG, "unsent message retry loop failed", it) }
            }
        }
    }

    /**
     * One retry pass. Text messages are re-encrypted and re-posted with the
     * same client id. Attachments whose upload already completed are re-posted
     * against the stored server attachment id.
     */
    suspend fun retryFailedMessages() = withContext(Dispatchers.IO) {
        if (!container.hasSession()) return@withContext
        retryMutex.withLock {
            val rows = try {
                dao.unsentOutgoing(RETRY_BATCH_LIMIT)
            } catch (e: Exception) {
                Log.w(TAG, "unsent message query failed", e)
                return@withContext
            }
            if (rows.isEmpty()) return@withContext
            var allSucceeded = true
            for (row in rows) {
                if (row.serverId != null) continue
                if (inFlightSendRows.putIfAbsent(row.id, true) != null) continue
                val ok = try {
                    retryUnsentRow(row)
                } finally {
                    inFlightSendRows.remove(row.id)
                }
                if (!ok) allSucceeded = false
            }
            if (allSucceeded) _lastError.value = null
        }
    }

    private suspend fun retryUnsentRow(row: ChatMessageEntity): Boolean {
        if (row.body.isEmpty()) return false
        if (AttachmentEnvelope.isAttachment(row.body) && row.attachmentId == null) {
            // The upload never completed or the server id was invalidated; there
            // is nothing to re-post, so skip the network entirely.
            if (row.status != "failed") dao.markFailed(row.id)
            return false
        }
        dao.markPending(row.id)
        return try {
            val (primary, envelopes) = encryptForSend(row.peerId, row.body)
            val sent = if (AttachmentEnvelope.isAttachment(row.body)) {
                val attachmentId = row.attachmentId
                if (attachmentId == null) {
                    // The upload itself never completed; there is no stored
                    // ciphertext to re-post, so keep the row marked failed.
                    dao.markFailed(row.id)
                    return false
                }
                val meta = AttachmentEnvelope.decode(row.body)
                val mediaKind = when {
                    meta == null -> "document"
                    AttachmentEnvelope.isAudio(meta) -> "voice"
                    meta.sticker -> "sticker"
                    meta.mime == "image/gif" -> "gif"
                    AttachmentEnvelope.isVideo(meta) && meta.videoNote -> "video_note"
                    AttachmentEnvelope.isVideo(meta) -> "video"
                    AttachmentEnvelope.isDocument(meta) -> "document"
                    else -> "photo"
                }
                api.sendMessage(
                    recipientId = row.peerId,
                    ciphertextB64 = primary,
                    envelopes = envelopes,
                    clientMessageId = row.clientId,
                    replyToId = row.replyToServerId,
                    messageType = "attachment",
                    attachmentId = attachmentId,
                    mediaKind = mediaKind,
                    allowRekeyedRetry = true
                )
            } else {
                api.sendMessage(
                    recipientId = row.peerId,
                    ciphertextB64 = primary,
                    envelopes = envelopes,
                    clientMessageId = row.clientId,
                    replyToId = row.replyToServerId,
                    messageType = "text",
                    mediaKind = "text",
                    allowRekeyedRetry = true
                )
            }
            dao.markSent(row.id, sent.id, sent.timestamp)
            Log.i(TAG, "resent unsent message ${row.clientId} -> ${sent.id}")
            true
        } catch (e: ApiException) {
            if (e.code == "ATTACHMENT_STATE_INVALID" && AttachmentEnvelope.isAttachment(row.body)) {
                // The server attachment expired or was already consumed; the
                // same id can never succeed, so stop retrying it.
                dao.clearAttachmentId(row.id)
                dao.markFailed(row.id)
                Log.w(TAG, "attachment for ${row.clientId} no longer valid, stopped retrying")
                return false
            }
            Log.w(TAG, "retry failed for ${row.clientId}", e)
            dao.markFailed(row.id)
            _lastError.value = e.message ?: e.javaClass.simpleName
            false
        } catch (e: Exception) {
            Log.w(TAG, "retry failed for ${row.clientId}", e)
            dao.markFailed(row.id)
            _lastError.value = e.message ?: e.javaClass.simpleName
            false
        }
    }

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
                readMutex.withLock {
                    val ids = try {
                        dao.unreadInboundServerIds(peerId)
                    } catch (e: Exception) {
                        Log.w(TAG, "read lookup failed for peer $peerId", e)
                        return@withLock
                    }

                    val now = System.currentTimeMillis() / 1000
                    val receiptsEnabled = container.readReceiptsEnabled()
                    // Mark server-backed rows read explicitly and only the ids
                    // we snapshotted. The blanket statement is limited to
                    // legacy server-less rows: a message arriving between the
                    // query and the update must stay unread so the next
                    // LaunchedEffect run acknowledges it instead of silently
                    // consuming it locally.
                    if (ids.isNotEmpty()) {
                        // Persist the pending receipt BEFORE marking the row
                        // read locally. If the process dies or the request
                        // fails, the next start/refresh replays the receipt.
                        if (receiptsEnabled) addPendingReadIds(ids)
                        dao.markInboundReadByServerIds(ids, now)
                    }
                    runCatching { dao.markAllInboundReadLocally(peerId, now) }
                    // Keep the notification seen floor in step with what is on
                    // screen, even if the screen's notification clear is delayed.
                    runCatching {
                        com.nanu.chat.signalpoc.fcm.MessageNotifier.markSeen(
                            container.context,
                            peerId,
                            dao.maxInboundServerIdForPeer(peerId)
                        )
                    }
                    if (ids.isEmpty() || !receiptsEnabled) return@withLock

                    try {
                        sendReadAck(ids)
                        clearPendingReadIds(ids)
                    } catch (e: Exception) {
                        Log.w(TAG, "read ack failed for $ids", e)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Sending
    // ---------------------------------------------------------------------

    /**
     * Encrypts [text] for every active peer device (plus this account's other
     * devices for sync) and returns the primary legacy ciphertext alongside the
     * per-device envelopes. Falls back to the legacy single ciphertext when the
     * peer has no registered device list.
     */
    private fun encryptForSend(peerId: Long, text: String): Pair<String, List<OutgoingEnvelope>> {
        val envelopes = signal.encryptForDevices(container.userId(), peerId, text, api)
        if (envelopes.isEmpty()) {
            val legacy = signal.encrypt(peerId, text, api)
            return B64.encode(legacy) to emptyList()
        }
        val primary = envelopes.firstOrNull { it.userId == peerId }?.ciphertextB64
            ?: B64.encode(signal.encrypt(peerId, text, api))
        return primary to envelopes
    }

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
        if (rowId > 0) inFlightSendRows[rowId] = true

        try {
            val (primary, envelopes) = encryptForSend(peerId, text)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                clientMessageId = clientId,
                replyToId = replyToServerId,
                messageType = "text",
                mediaKind = "text",
                envelopes = envelopes
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
        }
    }

    /**
     * Sends an image: the bytes are sealed with a one-off AES-256-GCM key and
     * uploaded as ciphertext; the key rides inside the Signal-encrypted body.
     * The server therefore only ever holds bytes it cannot read.
     */
    suspend fun sendImage(
        peerId: Long,
        bytes: ByteArray,
        width: Int,
        height: Int,
        replyToServerId: Long? = null,
        fileName: String = "photo.jpg",
        mime: String = "image/jpeg",
        sticker: Boolean = false,
        hd: Boolean = false,
        caption: String = "",
        viewOnce: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty image"))
        }

        val (payload, key) = AttachmentCrypto.seal(bytes)
        val body = AttachmentEnvelope.encode(
            AttachmentEnvelope.Meta(
                key = key,
                width = width,
                height = height,
                mime = mime,
                name = fileName,
                size = bytes.size.toLong(),
                sticker = sticker,
                hd = hd,
                caption = caption,
                viewOnce = viewOnce,
                thumb = AttachmentEnvelope.makeThumb(bytes)
            )
        )

        val clientId = UUID.randomUUID().toString()
        val rowId = dao.insert(
            ChatMessageEntity(
                serverId = null,
                clientId = clientId,
                peerId = peerId,
                body = body,
                outgoing = true,
                timestamp = System.currentTimeMillis() / 1000,
                status = STATUS_PENDING,
                replyToServerId = replyToServerId
            )
        )
        if (rowId > 0) inFlightSendRows[rowId] = true

        try {
            val attachmentId = api.uploadAttachment(payload)
            if (rowId > 0) {
                val path = AttachmentFiles.write(container.context, attachmentId, bytes)
                dao.setAttachment(rowId, attachmentId, path)
            }
            val (primary, envelopes) = encryptForSend(peerId, body)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                envelopes = envelopes,
                clientMessageId = clientId,
                replyToId = replyToServerId,
                messageType = "attachment",
                attachmentId = attachmentId,
                mediaKind = when {
                    sticker -> "sticker"
                    mime == "image/gif" -> "gif"
                    else -> "photo"
                }
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "image send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
        }
    }

    /**
     * Sends a video recorded in the in-app camera (or picked from the gallery)
     * through the same sealed-attachment path as photos. The envelope carries
     * duration, dimensions, a tiny poster frame and the round-note flag so the
     * receiver can draw WhatsApp's video bubble or circular video note.
     */
    suspend fun sendVideo(
        peerId: Long,
        bytes: ByteArray,
        width: Int,
        height: Int,
        durationMs: Long,
        fileName: String = "video.mp4",
        mime: String = "video/mp4",
        replyToServerId: Long? = null,
        hd: Boolean = false,
        caption: String = "",
        videoNote: Boolean = false,
        thumb: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty video"))
        }
        val (payload, key) = AttachmentCrypto.seal(bytes)
        val body = AttachmentEnvelope.encode(
            AttachmentEnvelope.Meta(
                key = key,
                width = width,
                height = height,
                mime = mime,
                name = fileName,
                size = bytes.size.toLong(),
                durationMs = durationMs,
                hd = hd,
                caption = caption,
                videoNote = videoNote,
                thumb = thumb
            )
        )
        val clientId = UUID.randomUUID().toString()
        val rowId = dao.insert(
            ChatMessageEntity(
                serverId = null,
                clientId = clientId,
                peerId = peerId,
                body = body,
                outgoing = true,
                timestamp = System.currentTimeMillis() / 1000,
                status = STATUS_PENDING,
                replyToServerId = replyToServerId
            )
        )
        if (rowId > 0) inFlightSendRows[rowId] = true
        try {
            val attachmentId = api.uploadAttachment(payload)
            if (rowId > 0) {
                val path = AttachmentFiles.write(container.context, attachmentId, bytes)
                dao.setAttachment(rowId, attachmentId, path)
            }
            val (primary, envelopes) = encryptForSend(peerId, body)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                envelopes = envelopes,
                clientMessageId = clientId,
                replyToId = replyToServerId,
                messageType = "attachment",
                attachmentId = attachmentId,
                mediaKind = if (videoNote) "video_note" else "video"
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "video send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
        }
    }

    /** Sends an arbitrary document through the same encrypted attachment path. */
    suspend fun sendDocument(
        peerId: Long,
        bytes: ByteArray,
        fileName: String,
        mime: String,
        replyToServerId: Long? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty file"))
        }
        val (payload, key) = AttachmentCrypto.seal(bytes)
        val body = AttachmentEnvelope.encode(
            AttachmentEnvelope.Meta(
                key = key,
                width = 0,
                height = 0,
                mime = mime,
                name = fileName,
                size = bytes.size.toLong()
            )
        )
        val clientId = UUID.randomUUID().toString()
        val rowId = dao.insert(
            ChatMessageEntity(
                serverId = null,
                clientId = clientId,
                peerId = peerId,
                body = body,
                outgoing = true,
                timestamp = System.currentTimeMillis() / 1000,
                status = STATUS_PENDING,
                replyToServerId = replyToServerId
            )
        )
        if (rowId > 0) inFlightSendRows[rowId] = true
        try {
            val attachmentId = api.uploadAttachment(payload)
            if (rowId > 0) {
                val path = AttachmentFiles.write(container.context, attachmentId, bytes)
                dao.setAttachment(rowId, attachmentId, path)
            }
            val (primary, envelopes) = encryptForSend(peerId, body)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                envelopes = envelopes,
                clientMessageId = clientId,
                replyToId = replyToServerId,
                messageType = "attachment",
                attachmentId = attachmentId,
                mediaKind = "document"
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "document send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
        }
    }

    /**
     * Streaming variant of [sendDocument] for arbitrarily large files: seals
     * the plaintext file to a temp ciphertext file on disk, uploads it without
     * buffering in memory, then caches the plaintext under the attachment id.
     * Ownership of [plaintext] passes to this call; it is moved into the cache
     * on success and deleted on failure.
     */
    suspend fun sendDocumentFile(
        peerId: Long,
        plaintext: File,
        fileName: String,
        mime: String,
        replyToServerId: Long? = null
    ): Result<Unit> = sendEncryptedFile(
        peerId = peerId,
        plaintext = plaintext,
        replyToServerId = replyToServerId,
        mediaKind = "document"
    ) { key, size ->
        AttachmentEnvelope.Meta(
            key = key,
            width = 0,
            height = 0,
            mime = mime,
            name = fileName,
            size = size
        )
    }

    /**
     * Streaming variant of [sendVideo] for gallery clips larger than memory:
     * the plaintext temp file is encrypted to disk and uploaded as ciphertext.
     */
    suspend fun sendVideoFile(
        peerId: Long,
        plaintext: File,
        width: Int,
        height: Int,
        durationMs: Long,
        fileName: String = "video.mp4",
        mime: String = "video/mp4",
        replyToServerId: Long? = null,
        hd: Boolean = false,
        caption: String = "",
        videoNote: Boolean = false,
        thumb: String? = null
    ): Result<Unit> = sendEncryptedFile(
        peerId = peerId,
        plaintext = plaintext,
        replyToServerId = replyToServerId,
        mediaKind = if (videoNote) "video_note" else "video"
    ) { key, size ->
        AttachmentEnvelope.Meta(
            key = key,
            width = width,
            height = height,
            mime = mime,
            name = fileName,
            size = size,
            durationMs = durationMs,
            hd = hd,
            caption = caption,
            videoNote = videoNote,
            thumb = thumb
        )
    }

    /**
     * Shared streaming send path for large attachments. Streams [plaintext]
     * through AES-GCM into a temp payload file, uploads that file, moves the
     * plaintext into the local attachment cache and posts the encrypted
     * attachment message pointing at the server row.
     */
    private suspend fun sendEncryptedFile(
        peerId: Long,
        plaintext: File,
        replyToServerId: Long?,
        mediaKind: String,
        meta: (key: String, size: Long) -> AttachmentEnvelope.Meta
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!plaintext.isFile || plaintext.length() == 0L) {
            plaintext.delete()
            return@withContext Result.failure(IllegalArgumentException("Empty file"))
        }
        val payload = AttachmentFiles.tempPayload(container.context)
        var clientId: String? = null
        var rowId = -1L
        try {
            val sealed = AttachmentCrypto.sealFile(plaintext, payload)
            val body = AttachmentEnvelope.encode(meta(sealed.key, sealed.plaintextSize))
            val id = UUID.randomUUID().toString()
            clientId = id
            rowId = dao.insert(
                ChatMessageEntity(
                    serverId = null,
                    clientId = id,
                    peerId = peerId,
                    body = body,
                    outgoing = true,
                    timestamp = System.currentTimeMillis() / 1000,
                    status = STATUS_PENDING,
                    replyToServerId = replyToServerId
                )
            )
            if (rowId > 0) inFlightSendRows[rowId] = true
            val attachmentId = api.uploadAttachment(payload)
            if (rowId > 0) {
                val path = AttachmentFiles.adopt(container.context, attachmentId, plaintext)
                dao.setAttachment(rowId, attachmentId, path)
            } else {
                plaintext.delete()
            }
            val (primary, envelopes) = encryptForSend(peerId, body)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                envelopes = envelopes,
                clientMessageId = id,
                replyToId = replyToServerId,
                messageType = "attachment",
                attachmentId = attachmentId,
                mediaKind = mediaKind
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "file send failed for ${clientId ?: "?"}", e)
            if (rowId > 0) dao.markFailed(rowId)
            plaintext.delete()
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
            payload.delete()
        }
    }

    /**
     * Sends a recorded voice note. The audio bytes take exactly the same
     * encrypted path as a photo; only the envelope metadata differs, which lets
     * the receiver render a player instead of an image.
     */
    suspend fun sendVoice(
        peerId: Long,
        bytes: ByteArray,
        durationMs: Long,
        replyToServerId: Long? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty recording"))
        }

        val (payload, key) = AttachmentCrypto.seal(bytes)
        val body = AttachmentEnvelope.encode(
            AttachmentEnvelope.Meta(
                key = key,
                width = 0,
                height = 0,
                mime = "audio/mp4",
                name = "voice.m4a",
                size = bytes.size.toLong(),
                durationMs = durationMs
            )
        )

        val clientId = UUID.randomUUID().toString()
        val rowId = dao.insert(
            ChatMessageEntity(
                serverId = null,
                clientId = clientId,
                peerId = peerId,
                body = body,
                outgoing = true,
                timestamp = System.currentTimeMillis() / 1000,
                status = STATUS_PENDING,
                replyToServerId = replyToServerId
            )
        )

        if (rowId > 0) inFlightSendRows[rowId] = true
        try {
            val attachmentId = api.uploadAttachment(payload)
            if (rowId > 0) {
                val path = AttachmentFiles.write(container.context, attachmentId, bytes)
                dao.setAttachment(rowId, attachmentId, path)
            }
            val (primary, envelopes) = encryptForSend(peerId, body)
            val sent = api.sendMessage(
                recipientId = peerId,
                ciphertextB64 = primary,
                envelopes = envelopes,
                clientMessageId = clientId,
                replyToId = replyToServerId,
                messageType = "attachment",
                attachmentId = attachmentId,
                mediaKind = "voice"
            )
            if (rowId > 0) dao.markSent(rowId, sent.id, sent.timestamp)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "voice send failed for $clientId", e)
            if (rowId > 0) dao.markFailed(rowId)
            _lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            if (rowId > 0) inFlightSendRows.remove(rowId)
        }
    }

    /**
     * Downloads, decrypts and caches the media behind [message]. Returns the
     * local file path, or null when the message carries no media or the
     * download/decrypt failed.
     */
    suspend fun loadAttachment(message: ChatMessageEntity): String? = withContext(Dispatchers.IO) {
        val attachmentId = message.attachmentId ?: return@withContext null
        AttachmentFiles.pathIfCached(container.context, attachmentId)?.let { cached ->
            // Backfill the user-visible folder for media cached by an older
            // build; new downloads are saved below. View-once media is never
            // copied out: it must not survive in the gallery.
            if (!message.outgoing) {
                val meta = AttachmentEnvelope.decode(message.body)
                if (meta != null &&
                    !meta.viewOnce &&
                    !AttachmentEnvelope.isSticker(meta) &&
                    !ReceivedMedia.isSaved(container.context, attachmentId, meta)
                ) {
                    runCatching {
                        ReceivedMedia.saveFromFile(
                            container.context,
                            attachmentId,
                            File(cached),
                            meta
                        )
                    }
                }
            }
            return@withContext cached
        }

        val meta = AttachmentEnvelope.decode(message.body) ?: return@withContext null
        val payload = AttachmentFiles.tempPayload(container.context)
        val plaintext = AttachmentFiles.tempPlaintext(container.context)
        try {
            try {
                api.downloadAttachmentToFile(attachmentId, payload)
            } catch (e: Exception) {
                Log.w(TAG, "attachment $attachmentId download failed", e)
                return@withContext null
            }
            val decrypted = AttachmentCrypto.openFile(payload, plaintext, meta.key)
            if (decrypted == null) {
                Log.w(TAG, "attachment $attachmentId failed to decrypt")
                plaintext.delete()
                return@withContext null
            }
            val path = AttachmentFiles.adopt(container.context, attachmentId, plaintext)
            if (path != null) {
                dao.setAttachmentPath(attachmentId, path)
                // Received media is copied into the WhatsApp-style NanuChat
                // media tree so it survives cache eviction. Photos and videos
                // are indexed by the gallery; stickers and GIFs stay out of it
                // (`.nomedia`). View-once media stays in the app-private cache
                // only, so it never reaches the gallery or a file manager.
                if (!message.outgoing && !meta.viewOnce && !AttachmentEnvelope.isSticker(meta)) {
                    runCatching {
                        ReceivedMedia.saveFromFile(
                            container.context,
                            attachmentId,
                            File(path),
                            meta
                        )
                    }
                }
            } else {
                plaintext.delete()
            }
            path
        } finally {
            payload.delete()
            if (plaintext.exists()) plaintext.delete()
        }
    }

    /**
     * A freshly received sticker is already on disk in the public sticker
     * folder, so the picker only needs to re-read it. Without this the sticker
     * would stay invisible until the next cold start.
     */
    private fun publishSticker(meta: AttachmentEnvelope.Meta) {
        if (!AttachmentEnvelope.isSticker(meta)) return
        runCatching { container.stickerStore.refresh() }
    }

    // ---------------------------------------------------------------------
    // Typing indicator
    // ---------------------------------------------------------------------
    @Volatile
    private var typingJob: Job? = null

    /** The peer the running [typingJob] is announcing, so a stop is targeted. */
    private var typingJobPeer: Long? = null

    /**
     * Starts (or restarts) the typing indicator loop for [peerId]. The frame
     * is sent immediately and then refreshed every 5 s so a dropped reconnect
     * cannot leave the peer's indicator running: it expires after ~6 s.
     *
     * The loop is capped and always owned by [typingJobPeer]: an unterminated
     * loop used to survive the chat screen being closed and keep announcing
     * "typing" to a conversation nobody was looking at.
     */
    fun startTyping(peerId: Long) {
        typingJob?.cancel()
        typingJobPeer = peerId
        typingJob = scope.launch {
            try {
                sendTypingFrame(peerId, true)
                var refreshes = 0
                while (refreshes < MAX_TYPING_REFRESHES) {
                    delay(TYPING_REFRESH_MS)
                    sendTypingFrame(peerId, true)
                    refreshes++
                }
            } finally {
                // If the loop ends by itself (cap reached), make sure the peer
                // is told to hide the indicator.
                if (typingJobPeer == peerId) {
                    typingJobPeer = null
                    sendTypingFrame(peerId, false)
                }
            }
        }
    }

    /** Stops the typing indicator for [peerId]. Safe to call repeatedly. */
    fun stopTyping(peerId: Long) {
        if (typingJobPeer == peerId) {
            typingJob?.cancel()
            typingJob = null
            typingJobPeer = null
        }
        scope.launch { sendTypingFrame(peerId, false) }
    }

    /**
     * Cancels whatever typing loop is running. Used when the socket goes away
     * or the app leaves the foreground, so no conversation is left "typing".
     */
    fun stopAllTyping() {
        val peer = typingJobPeer ?: return
        typingJob?.cancel()
        typingJob = null
        typingJobPeer = null
        scope.launch { sendTypingFrame(peer, false) }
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
    // Editing
    // ---------------------------------------------------------------------

    /**
     * Edits an outgoing message: the new text is re-encrypted for the peer,
     * sent to the server, and written back to the local row. The server keeps
     * the old ciphertext in `edited_body`; the client stores the new body and
     * the edit timestamp so the bubble can show "Edited".
     *
     * Returns true when the edit succeeded so the UI can leave edit mode.
     */
    suspend fun editMessage(serverId: Long, peerId: Long, newText: String): Boolean =
        withContext(Dispatchers.IO) {
            if (newText.isBlank()) return@withContext false
            try {
                val previous = dao.findByServerId(serverId)?.body
                val (primary, envelopes) = encryptForSend(peerId, newText)
                val editedAt = api.editMessage(serverId, primary, envelopes)
                val timestamp = if (editedAt > 0) editedAt else System.currentTimeMillis() / 1000
                dao.updateEdited(serverId, newText, timestamp, previous)
                true
            } catch (e: Exception) {
                Log.w(TAG, "edit failed for $serverId", e)
                _lastError.value = e.message ?: e.javaClass.simpleName
                false
            }
        }

    // ---------------------------------------------------------------------
    // Message Reactions
    // ---------------------------------------------------------------------

    /**
     * Adds or replaces this user's reaction. The server keeps one reaction per
     * user, so the local row for this user is replaced rather than appended.
     */
    fun addReaction(serverId: Long, emoji: String) {
        val userId = container.userId()
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    api.addReaction(serverId, emoji)
                    val withoutMine = dao.findByServerId(serverId)?.reactions.orEmpty()
                        .filter { it.userId != userId }
                    writeReactions(serverId, withoutMine + Reaction(emoji, userId))
                } catch (e: Exception) {
                    Log.w(TAG, "add reaction failed for $serverId", e)
                    _lastError.value = e.message ?: e.javaClass.simpleName
                }
            }
        }
    }

    /**
     * Removes the given emoji from a message. Removing a reaction that is not
     * there is a no-op, so tapping a chip that is already gone stays safe.
     */
    fun removeReaction(serverId: Long, emoji: String) {
        val userId = container.userId()
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    api.removeReaction(serverId, emoji)
                    val remaining = dao.findByServerId(serverId)?.reactions.orEmpty()
                        .filter { it.emoji != emoji && it.userId != userId }
                    writeReactions(serverId, remaining)
                } catch (e: Exception) {
                    Log.w(TAG, "remove reaction failed for $serverId", e)
                    _lastError.value = e.message ?: e.javaClass.simpleName
                }
            }
        }
    }

    /** The emoji this user reacted with on a message, or null. */
    suspend fun getMyReaction(serverId: Long): String? = withContext(Dispatchers.IO) {
        val userId = container.userId()
        dao.findByServerId(serverId)?.reactions.orEmpty()
            .firstOrNull { it.userId == userId }
            ?.emoji
    }

    /**
     * Persists reactions as the object form the type converter expects. Rows
     * written by older builds (plain emoji arrays) are normalised here, so a
     * JSON path update never has to depend on the stored shape.
     */
    private fun writeReactions(serverId: Long, reactions: List<Reaction>) {
        val json = if (reactions.isEmpty()) {
            null
        } else {
            JSONObject().put("reactions", JSONArray(reactions.map {
                JSONObject().put("emoji", it.emoji).put("user_id", it.userId)
            })).toString()
        }
        dao.setReactions(serverId, json)
    }

    // ---------------------------------------------------------------------
    // Pin / Star
    // ---------------------------------------------------------------------

    /**
     * Toggles the shared pin state. The server owns the pin (PATCH
     * /messages/{id}/pin) and broadcasts it to the peer and every linked
     * device; the local row updates optimistically and is rolled back if the
     * request fails so both participants never see divergent pins.
     */
    fun setPinned(serverId: Long, pinned: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) {
                val before = dao.findByServerId(serverId)
                try {
                    dao.setPinned(serverId, pinned, if (pinned) System.currentTimeMillis() else 0L)
                    val response = api.setPinned(serverId, pinned)
                    dao.setPinned(
                        serverId,
                        response.pinned,
                        if (response.pinned) response.pinnedAt * 1000L else 0L
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "set pinned failed for $serverId", e)
                    runCatching {
                        dao.setPinned(serverId, before?.pinned ?: false, before?.pinnedAt ?: 0L)
                    }
                    _lastError.value = e.message ?: e.javaClass.simpleName
                }
            }
        }
    }

    /** Toggles the starred state of a message (local only; server not yet notified). */
    fun setStarred(serverId: Long, starred: Boolean) {
        scope.launch {
            try {
                dao.setStarred(serverId, starred)
            } catch (e: Exception) {
                Log.w(TAG, "set starred failed for $serverId", e)
                _lastError.value = e.message ?: e.javaClass.simpleName
            }
        }
    }

    /** Marks a view-once message as opened so the media is never shown again. */
    fun markViewOnceOpened(serverId: Long) {
        scope.launch {
            try {
                dao.markViewOnceOpened(serverId)
            } catch (e: Exception) {
                Log.w(TAG, "mark view-once opened failed for $serverId", e)
                _lastError.value = e.message ?: e.javaClass.simpleName
            }
        }
    }

    /**
     * Receiver side: tells the sender the one-time photo was viewed. It reuses
     * the read receipt for this single message, which the sender renders as
     * "Opened". View-once rows are excluded from the normal read sweep, so this
     * fires only when the photo is actually opened.
     */
    fun markViewOnceRead(serverId: Long) {
        scope.launch {
            withContext(Dispatchers.IO) {
                readMutex.withLock {
                    val now = System.currentTimeMillis() / 1000
                    val receiptsEnabled = container.readReceiptsEnabled()
                    if (receiptsEnabled) addPendingReadIds(listOf(serverId))
                    // The recipient row is inbound (outgoing = 0); using the
                    // sender-side helper never touched it.
                    runCatching { dao.markInboundReadByServerIds(listOf(serverId), now) }
                    if (!receiptsEnabled) return@withLock
                    try {
                        sendReadAck(listOf(serverId))
                        clearPendingReadIds(listOf(serverId))
                    } catch (e: Exception) {
                        Log.w(TAG, "view-once read ack failed for $serverId", e)
                    }
                }
            }
        }
    }

    /**
     * Clears this conversation on this device (Signal's "Clear chat"). Rows
     * become tombstones, so a later sync will not re-insert the history.
     */
    fun clearConversation(peerId: Long) {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { dao.hideConversationLocally(peerId) }
                    .onFailure { Log.w(TAG, "clear conversation failed for $peerId", it) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------

    /**
     * Searches this conversation's decrypted bodies for [query]. E2EE means the
     * server cannot search, so this runs against the local SQLCipher cache.
     * Returns an empty list for a blank query.
     */
    suspend fun search(peerId: Long, query: String): List<ChatMessageEntity> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            try {
                dao.searchForPeer(peerId, trimmed)
            } catch (e: Exception) {
                Log.w(TAG, "search failed for $peerId", e)
                emptyList()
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

    /** Sends one call-signalling frame on the live socket. */
    fun sendCallSignal(type: String, payload: JSONObject): Boolean {
        val client = ws ?: return false
        if (!client.isOpen()) return false
        return client.send(type, payload)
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
                    if (!repairQueue.isEmpty()) {
                        scheduleEnvelopeRepairFlush(immediate = true)
                    }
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
                            syncHistory(force = true)
                            syncHistoricEnvelopes()
                        }
                    }
                    hasConnectedOnce = true
                    // A missed message_delivered frame is recovered by the
                    // delivered_at values sync reads back.
                    retryPendingAcks()
                    scope.launch { retryFailedMessages() }
                }

                override fun onFrame(type: String, payload: JSONObject) {
                    when (type) {
                        "new_message" -> scope.launch { storePushed(payload) }
                        "message_delivered" -> scope.launch { applyDelivered(payload) }
                        "message_read" -> scope.launch { applyRead(payload) }
                        "message_deleted" -> scope.launch { applyDeleted(payload) }
                        "message_edited" -> scope.launch { applyEdited(payload) }
                        "message_reaction_added" -> scope.launch { applyReactionAdded(payload) }
                        "message_reaction_removed" -> scope.launch { applyReactionRemoved(payload) }
                        "message_pinned" -> scope.launch { applyPinChanged(payload, pinned = true) }
                        "message_unpinned" -> scope.launch { applyPinChanged(payload, pinned = false) }
                        "privacy_updated" -> scope.launch { applyPrivacyUpdated(payload) }
                        "history_synced" -> scope.launch { syncHistory(force = true) }
                        "history_request" -> scope.launch {
                            val requester = payload.optString("requester_device_id")
                            val repairs = payload.optJSONArray("message_ids")?.let { array ->
                                (0 until array.length()).mapNotNull { index ->
                                    array.optLong(index, 0L).takeIf { it > 0L }
                                }
                            }.orEmpty()
                            backfillHistoryForRequester(requester, repairs)
                        }
                        "call_incoming", "call_ringing", "call_answer", "call_ice",
                        "call_decline", "call_busy", "call_end",
                        "call_ended", "call_unavailable",
                        "call_upgrade", "call_upgrade_answer",
                        "call_upgrade_request", "call_upgrade_accept",
                        "call_upgrade_decline" -> {
                            container.callManager.onSignal(type, payload)
                        }
                        "typing" -> {
                            val typing = payload.optBoolean("typing", false)
                            val from = payload.optLong("user_id", 0L).takeIf { it > 0L }
                                ?: payload.optLong("recipient_id", 0L).takeIf { it > 0L }
                            if (from != null && from != container.userId() && isKnownPeer(from)) {
                                applyPeerTyping(from, typing)
                            }
                        }
                        "user_status" -> {
                            val userId = payload.optLong("user_id", 0L)
                            if (userId <= 0L || userId == container.userId()) return@onFrame
                            if (!isKnownPeer(userId)) return@onFrame
                            val online = payload.optBoolean("online", false)
                            val lastSeenAt = if (payload.isNull("last_seen_at")) null else payload.optLong("last_seen_at").takeIf { it > 0L }
                            val presenceVisible = payload.optBoolean("presence_visible", true)
                            val known = _presenceByUser.value[userId]
                            val peer = Peer(
                                id = userId,
                                // user_status carries no name; keep the one we
                                // already learned from REST.
                                username = known?.username.orEmpty(),
                                online = online,
                                lastSeenAt = lastSeenAt,
                                presenceVisible = presenceVisible,
                                readReceipts = known?.readReceipts ?: true
                            )
                            presenceFrameAt[userId] = System.currentTimeMillis() / 1000
                            _presenceByUser.update { it + (userId to peer) }
                            // A peer that just went offline cannot be typing:
                            // their stop frame may never have been sent.
                            if (!online && _typingPeer.value == userId) {
                                typingExpiryJob?.cancel()
                                typingExpiryJob = null
                                _typingPeer.value = null
                            }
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
     * Whether [userId] is someone this account actually has a conversation
     * list entry for. Guards against a stray presence/typing frame (or a
     * server-side fan-out bug) painting a header it does not belong to.
     */
    private fun isKnownPeer(userId: Long): Boolean {
        val known = _peers.value
        // Before the first peer fetch nothing is filtered: the alternative is
        // dropping legitimate status for the first seconds after a cold start.
        return known.isEmpty() || known.any { it.id == userId }
    }

    /**
     * Applies a typing state reported by [peerId]. A server restart or a killed
     * sender cannot send `typing: false`, so the indicator auto-expires locally.
     */
    private fun applyPeerTyping(peerId: Long, typing: Boolean) {
        Log.d(TAG, "peer $peerId typing=$typing")
        typingExpiryJob?.cancel()
        if (!typing) {
            if (_typingPeer.value == peerId) _typingPeer.value = null
            return
        }
        _typingPeer.value = peerId
        typingExpiryJob = scope.launch {
            delay(TYPING_TIMEOUT_MS)
            if (_typingPeer.value == peerId) _typingPeer.value = null
        }
    }

    /** Drops every transient peer state after a socket drop. */
    private fun clearTransientPeerState() {
        _typingPeer.value = null
        typingExpiryJob?.cancel()
        typingExpiryJob = null
        _presenceByUser.value = emptyMap()
        presenceFrameAt.clear()
    }

    private suspend fun storePushed(payload: JSONObject) = withContext(Dispatchers.IO) {
        val serverId = payload.optLong("id")
        val sender = payload.optLong("sender_id")
        val ciphertext = payload.optString("ciphertext")
        if (serverId == 0L || sender == 0L || ciphertext.isEmpty()) return@withContext
        val selfId = container.userId()
        val recipient = payload.optLong("recipient_id", 0L).takeIf { it > 0L } ?: selfId
        if (dao.existsByServerId(serverId)) {
            // Already stored but possibly never ACKed (e.g. a failed ACK while
            // the app was frozen). Acknowledge now that we are processing it.
            if (sender != selfId && !ackPending.contains(serverId)) sendDeliveryAcks(listOf(serverId))
            return@withContext
        }

        // Persist through the same path as REST sync. Decrypting here and NOT
        // storing used to consume the message key and then make the later REST
        // fetch fail as a duplicate, permanently losing the message (and
        // stalling the sync cursor behind it).
        val senderSignalDeviceId = payload.optInt("sender_signal_device_id", 1)
            .takeIf { it > 0 } ?: 1
        val stored = storeRemote(
            serverId = serverId,
            senderId = sender,
            recipientId = recipient,
            ciphertext = ciphertext,
            clientMessageId = payload.optString("client_message_id"),
            timestamp = payload.optLong("timestamp", System.currentTimeMillis() / 1000),
            replyToId = if (payload.has("reply_to_id") && !payload.isNull("reply_to_id")) {
                payload.getLong("reply_to_id")
            } else {
                null
            },
            attachmentId = if (payload.has("attachment_id") && !payload.isNull("attachment_id")) {
                payload.getLong("attachment_id").takeIf { it > 0L }
            } else {
                null
            },
            senderSignalDeviceId = senderSignalDeviceId
        )
        if (stored == StoreOutcome.STORED) {
            val incoming = sender != selfId
            if (incoming) sendDeliveryAcks(listOf(serverId))
            if (!incoming) return@withContext
            // The WebSocket path used to store silently, which meant a message
            // arriving while the app was alive-but-backgrounded produced no
            // notification (FCM is suppressed while the socket is connected).
            // Post one here unless the user is already reading that conversation.
            if (!container.isConversationActive(sender)) {
                runCatching {
                    val row = dao.findByServerId(serverId)
                    // A message that is already marked read locally must not
                    // alert again if a slow socket frame arrives after sync.
                    if (row?.readAt == null) {
                        val preview = row
                            ?.let { com.nanu.chat.signalpoc.data.AttachmentEnvelope.preview(it.body) }
                            ?.takeIf { it.isNotBlank() }
                        val fallback = preview == null
                        val name = container.peerName(sender) ?: "User $sender"
                        com.nanu.chat.signalpoc.fcm.MessageNotifier.showMessage(
                            context = container.context,
                            peerId = sender,
                            senderName = name,
                            body = preview ?: "New message",
                            messageId = serverId,
                            isFallback = fallback
                        )
                    }
                }.onFailure { Log.w(TAG, "websocket notification failed for $serverId", it) }
            } else {
                // The conversation is on screen: raise its seen floor so a
                // later push/retry for this same id cannot post a banner.
                runCatching {
                    com.nanu.chat.signalpoc.fcm.MessageNotifier.markSeen(
                        container.context,
                        sender,
                        serverId
                    )
                }
            }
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

    /**
     * Applies an account-wide privacy change pushed to conversation partners
     * and linked devices. Own changes update the local flags; peers' changes
     * immediately hide/show presence and read state reciprocally.
     */
    private suspend fun applyPrivacyUpdated(payload: JSONObject) = withContext(Dispatchers.IO) {
        val userId = payload.optLong("user_id", 0L)
        if (userId <= 0L) return@withContext
        val presence = payload.optBoolean("presence_visible", true)
        val readReceipts = payload.optBoolean("read_receipts", true)
        if (userId == container.userId()) {
            container.applyPrivacyFromServer(presence, readReceipts)
        } else {
            val known = _presenceByUser.value[userId]
            val listed = _peers.value.firstOrNull { it.id == userId }
            val peer = Peer(
                id = userId,
                username = known?.username?.ifBlank { listed?.username.orEmpty() }
                    ?: listed?.username.orEmpty(),
                online = if (presence) (known?.online ?: listed?.online ?: false) else false,
                lastSeenAt = if (presence) (known?.lastSeenAt ?: listed?.lastSeenAt) else null,
                presenceVisible = presence,
                readReceipts = readReceipts
            )
            if (!presence) {
                presenceFrameAt[userId] = System.currentTimeMillis() / 1000
            }
            _presenceByUser.update { it + (userId to peer) }
            _peers.update { list ->
                list.map {
                    if (it.id == userId) {
                        it.copy(
                            online = peer.online,
                            lastSeenAt = peer.lastSeenAt,
                            presenceVisible = presence,
                            readReceipts = readReceipts
                        )
                    } else {
                        it
                    }
                }.also { container.cachePeers(it) }
            }
            // If presence became visible again, refresh the authoritative
            // online/last-seen snapshot from REST.
            if (presence) {
                // Reuse the peer refresh path without emitting a typing state.
                runCatching { refreshPeers() }
            }
        }
        if (userId == container.userId()) {
            runCatching { refreshPeers() }
        }
    }

    /** Applies a message_read frame to the sender's own stored rows. */
    private suspend fun applyRead(payload: JSONObject) = withContext(Dispatchers.IO) {
        // Read receipts are reciprocal; ignore a stray frame while disabled
        // locally so stored rows never show blue ticks against the user's will.
        if (!container.privacy.value.readReceipts) return@withContext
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

    /**
     * Applies a message_reaction_added frame.
     */
    private suspend fun applyReactionAdded(payload: JSONObject) = withContext(Dispatchers.IO) {
        val messageId = payload.optLong("message_id", 0L)
        val emoji = payload.optString("emoji", "")
        val userId = payload.optLong("user_id", 0L)
        val added = payload.optBoolean("added", true)
        if (messageId == 0L || emoji.isEmpty() || userId == 0L) return@withContext
        val withoutTheirs = dao.findByServerId(messageId)?.reactions.orEmpty()
            .filter { it.userId != userId }
        writeReactions(
            messageId,
            if (added) withoutTheirs + Reaction(emoji, userId) else withoutTheirs
        )
    }

    /**
     * Applies a message_reaction_removed frame.
     */
    private suspend fun applyReactionRemoved(payload: JSONObject) = withContext(Dispatchers.IO) {
        val messageId = payload.optLong("message_id", 0L)
        val userId = payload.optLong("user_id", 0L)
        if (messageId == 0L || userId == 0L) return@withContext
        writeReactions(
            messageId,
            dao.findByServerId(messageId)?.reactions.orEmpty()
                .filter { it.userId != userId }
        )
    }

    /**
     * Applies a message_pinned / message_unpinned frame. Pins are shared by
     * both participants and all linked devices; a pin for a message this
     * device has not stored yet is a no-op (the message carries its pin state
     * when it syncs in, and syncPins reconciles pins on reconnect).
     */
    private suspend fun applyPinChanged(payload: JSONObject, pinned: Boolean) = withContext(Dispatchers.IO) {
        val messageId = payload.optLong("message_id", 0L)
        if (messageId == 0L) return@withContext
        val nowPinned = payload.optBoolean("pinned", pinned)
        val pinnedAtMs = if (nowPinned) {
            payload.optLong("pinned_at", 0L).takeIf { it > 0L }?.times(1000L)
                ?: System.currentTimeMillis()
        } else {
            0L
        }
        dao.setPinned(messageId, nowPinned, pinnedAtMs)
    }

    /**
     * Applies a message_edited frame. The new ciphertext is decrypted with the
     * Signal session before it is written back to the row.
     */
    private suspend fun applyEdited(payload: JSONObject) = withContext(Dispatchers.IO) {
        val messageId = payload.optLong("message_id", 0L)
        val ciphertext = payload.optString("ciphertext", "")
        val editedAt = payload.optLong("edited_at", 0L)
        if (messageId == 0L || ciphertext.isEmpty() || editedAt == 0L) return@withContext
        val existing = dao.findByServerId(messageId) ?: return@withContext
        val senderId = payload.optLong("sender_id", existing.peerId)
        val selfId = container.userId()
        val decryptName = if (senderId == selfId) selfId else existing.peerId
        val senderSignalDeviceId = payload.optInt("sender_signal_device_id", 1)
            .takeIf { it > 0 } ?: 1
        val text = try {
            signal.decrypt(decryptName, senderSignalDeviceId, B64.decode(ciphertext))
        } catch (e: Exception) {
            Log.w(TAG, "edit decrypt failed for $messageId", e)
            null
        } ?: return@withContext
        dao.updateEdited(messageId, text, editedAt, existing.body)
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
        deletedAt: Long? = null,
        attachmentId: Long? = null,
        reactions: List<String> = emptyList(),
        authoritativeReactions: Boolean = false,
        pinned: Boolean = false,
        /** Unix seconds when pinned, as returned by the server. */
        pinnedAt: Long = 0L,
        authoritativePins: Boolean = false,
        senderSignalDeviceId: Int = 1,
        isHistory: Boolean = false
    ): StoreOutcome {
        val selfId = container.userId()
        val outgoing = senderId == selfId

        if (dao.existsByServerId(serverId)) {
            // Row known - repair state that changed while this process was dead
            // or disconnected (WS frames are missed in that window).
            if (deletedAt != null) {
                dao.markDeletedForEveryone(serverId, deletedAt)
            }
            if (replyToId != null) {
                dao.setReplyToIfNull(serverId, replyToId)
            }
            // Pins are shared, server-authoritative state: mirror the server
            // on rows that were stored before a pin was set or cleared on the
            // peer / another linked device.
            if (authoritativePins) {
                dao.setPinned(serverId, pinned, if (pinned) pinnedAt * 1000L else 0L)
            }
            // Reactions are server-authoritative: apply the full set so a
            // reaction made on the other device (or while offline) appears.
            // The payload carries emoji only, so ids we already learned from
            // a realtime frame are preserved; unknown ones become anonymous.
            if (authoritativeReactions) {
                val known = dao.findByServerId(serverId)?.reactions.orEmpty()
                    .filter { it.userId != 0L }
                    .associateBy { it.emoji }
                val merged = reactions.distinct().map { emoji ->
                    known[emoji] ?: Reaction(emoji, 0L)
                }
                dao.setReactions(
                    serverId,
                    JSONObject().put("reactions", JSONArray(merged.map {
                        JSONObject().put("emoji", it.emoji).put("user_id", it.userId)
                    })).toString()
                )
            }
            if (outgoing) {
                if (deliveredAt != null) {
                    dao.markDeliveredByServerIds(listOf(serverId), deliveredAt)
                }
                if (readAt != null) {
                    dao.markReadByServerIds(listOf(serverId), readAt)
                }
            }
            return StoreOutcome.STORED
        }

        // A tombstone for a message this device never received has nothing to
        // show; inserting it would invent a placeholder for unseen content.
        if (deletedAt != null) return StoreOutcome.SKIPPED

        val peerId = if (outgoing) recipientId else senderId
        // A synced outgoing message from another linked device is encrypted
        // from our own account (sender == self) to this device. Backfilled
        // history is always encrypted by another own installation, even when
        // the original message came from a peer.
        val decryptName = if (isHistory || outgoing) selfId else peerId

        var failed = false
        val text = try {
            signal.decrypt(decryptName, senderSignalDeviceId, B64.decode(ciphertext))
        } catch (e: org.signal.libsignal.protocol.InvalidVersionException) {
            // Ciphertext version mismatch (e.g., version 6 vs expected).
            // The ciphertext format is incompatible; session reset won't fix this.
            Log.w(TAG, "sync decrypt version mismatch for $serverId (peer $peerId)")
            signal.resetSession(decryptName, senderSignalDeviceId)
            failed = true
            null
        } catch (e: org.signal.libsignal.protocol.NoSessionException) {
            // No session exists - drop local state so next send re-establishes.
            Log.w(TAG, "sync decrypt no session for $serverId (peer $peerId), resetting session")
            signal.resetSession(decryptName, senderSignalDeviceId)
            failed = true
            null
        } catch (e: org.signal.libsignal.protocol.UntrustedIdentityException) {
            // A legitimate reinstall/re-link changed the pinned identity key.
            // Refresh the authenticated server directory explicitly; until it
            // lands the envelope stays queued for repair.
            Log.w(TAG, "identity changed for $decryptName/$senderSignalDeviceId; reconciling server identity")
            signal.resetSession(decryptName, senderSignalDeviceId)
            scheduleIdentityRefresh(decryptName)
            failed = true
            null
        } catch (e: Exception) {
            // Stale/desynced session: drop it so the next PreKey from this
            // device (or a repair re-upload) establishes a clean session.
            Log.e(TAG, "sync decrypt failed for $serverId", e)
            signal.resetSession(decryptName, senderSignalDeviceId)
            failed = true
            null
        }

        if (failed) {
            // Ask the account's other installation to re-encrypt a fresh
            // envelope for this message instead of losing it silently.
            queueEnvelopeRepair(serverId)
            return StoreOutcome.DECRYPT_FAILED
        }

        // A null result means the session already consumed this ciphertext
        // (duplicate delivery). Nothing to show, so do not invent a row.
        if (text == null) return StoreOutcome.SKIPPED

        dao.insert(
            ChatMessageEntity(
                serverId = serverId,
                clientId = clientMessageId,
                peerId = peerId,
                body = text,
                outgoing = outgoing,
                timestamp = timestamp,
                status = if (outgoing && deliveredAt != null) STATUS_DELIVERED
                else if (outgoing) STATUS_SENT else STATUS_DELIVERED,
                deliveredAt = if (outgoing) deliveredAt else if (isHistory) timestamp else null,
                readAt = if (outgoing) readAt else if (isHistory) (readAt ?: timestamp) else null,
                replyToServerId = replyToId,
                attachmentId = attachmentId,
                reactions = reactions.distinct().map { Reaction(it, 0L) }.ifEmpty { null },
                pinned = pinned,
                pinnedAt = if (pinned) pinnedAt * 1000L else 0L
            )
        )
        return StoreOutcome.STORED
    }

    companion object {
        private const val TAG = "ChatRepository"
        private const val PAGE_SIZE = 100

        /** Minimum gap between implicit history sweeps on resume. */
        private const val HISTORY_SWEEP_COOLDOWN_MS = 30_000L

        /** Upper bound on pages in one history sweep/backfill pass. */
        private const val MAX_HISTORY_PAGES = 500

        /** IDs requested per history-needed page (server max 200). */
        private const val HISTORY_BACKFILL_PAGE = 200

        /** How long to coalesce undecryptable-envelope reports before sending. */
        private const val ENVELOPE_REPAIR_DEBOUNCE_MS = 1_500L

        /** Server caps one invalidation batch at 200 message IDs. */
        private const val ENVELOPE_REPAIR_BATCH = 200

        /** First retry delay after a failed envelope-repair request. */
        private const val ENVELOPE_REPAIR_RETRY_MS = 5_000L

        /** Upper bound for exponential backoff of failed repair batches. */
        private const val ENVELOPE_REPAIR_MAX_RETRY_MS = 120_000L

        /** Gap before rescanning all history once a full historic pass finishes. */
        private const val HISTORIC_SWEEP_COOLDOWN_MS = 30 * 60 * 1000L

        /** Pages (100 messages each) processed per historic sweep invocation. */
        private const val MAX_HISTORIC_SWEEP_PAGES = 10

        /**
         * How many recent messages the delivery-status sweep re-reads. Small
         * enough to stay cheap; enough to cover realistic offline gaps.
         */
        private const val STATUS_SWEEP_LIMIT = 50

        /**
         * Window in which a second catch-up request (process start, ViewModel
         * init, first resume) is folded into the one already running or just
         * finished instead of repeating the same network round trips.
         */
        private const val COLD_START_WINDOW_MS = 3_000L

        /**
         * A typing indicator is refreshed by the sender every 5 s. If the
         * refresh stops (sender killed the app, network died), the indicator
         * must disappear on its own.
         */
        private const val TYPING_TIMEOUT_MS = 5_000L

        /** Refresh cadence of the sender's typing loop. */
        private const val TYPING_REFRESH_MS = 5_000L

        /**
         * Hard cap on the sender's typing loop (5 minutes). A normal typist is
         * stopped by the idle timer long before this; the cap only bounds a
         * loop whose cancellation was lost.
         */
        private const val MAX_TYPING_REFRESHES = 60

        /** Must stay well under the server's 90 s stale-presence window. */
        private const val HEARTBEAT_INTERVAL_MS = 30_000L

        /** How often unsent outgoing messages are retried automatically. */
        private const val RETRY_INTERVAL_MS = 10_000L

        /** Maximum unsent rows processed in one retry pass. */
        private const val RETRY_BATCH_LIMIT = 50

        /**
         * How often a peer's identity is compared with the server. Cheap, but
         * there is no reason to re-check on every resume.
         */
        private const val IDENTITY_CHECK_TTL_MS = 5 * 60 * 1000L

        const val STATUS_PENDING = "pending"
        const val STATUS_SENT = "sent"
        const val STATUS_DELIVERED = "delivered"
        const val STATUS_FAILED = "failed"
    }
}
