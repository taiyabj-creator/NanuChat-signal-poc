package com.nanu.chat.signalpoc

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.nanu.chat.signalpoc.backup.BackupManager
import com.nanu.chat.signalpoc.call.CallLogStore
import com.nanu.chat.signalpoc.call.CallManager
import com.nanu.chat.signalpoc.crypto.SignalManager
import com.nanu.chat.signalpoc.data.AvatarStore
import com.nanu.chat.signalpoc.data.ChatDatabase
import com.nanu.chat.signalpoc.data.ChatDatabaseFactory
import com.nanu.chat.signalpoc.data.ChatRepository
import com.nanu.chat.signalpoc.data.EnvelopeRepairStorage
import com.nanu.chat.signalpoc.data.MediaAutoDownload
import com.nanu.chat.signalpoc.data.ReceivedMedia
import com.nanu.chat.signalpoc.data.SharedPrefsEnvelopeRepairStorage
import com.nanu.chat.signalpoc.data.StickerStore
import com.nanu.chat.signalpoc.net.ApiClient
import com.nanu.chat.signalpoc.net.Me
import com.nanu.chat.signalpoc.net.Peer
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import com.nanu.chat.signalpoc.ui.theme.WallpaperPreset
import com.nanu.chat.signalpoc.ui.theme.wallpaperById
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Account-wide privacy flags mirrored from the server plus this device role. */
data class PrivacySettings(
    val presenceVisible: Boolean,
    val readReceipts: Boolean,
    val isPrimary: Boolean
)

/**
 * Minimal dependency container. Everything expensive (SQLCipher, libsignal,
 * Room) is created lazily on the background executor, never on the main thread.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    init {
        // Older builds saved every attachment into Pictures/NanuChat as a
        // JPEG. Move real photos to the new media tree and remove the sticker,
        // GIF and voice-note rows so they stop appearing in the gallery.
        Thread({
            runCatching { ReceivedMedia.migrateLegacyGallery(appContext) }
        }, "media-migrate").apply { isDaemon = true }.start()
    }

    val prefs: SharedPreferences =
        appContext.getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------
    // Appearance (dark mode + chat wallpaper)
    // ---------------------------------------------------------------------

    private val _themeMode = MutableStateFlow(
        ThemeMode.fromId(prefs.getString(KEY_THEME_MODE, null))
    )

    /** System / Light / Dark, observed by the activity and Settings. */
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.id).apply()
        _themeMode.value = mode
    }

    private val _wallpaper = MutableStateFlow(
        wallpaperById(prefs.getString(KEY_WALLPAPER, null))
    )

    /** Selected chat background, observed by the chat canvas and Settings. */
    val wallpaper: StateFlow<WallpaperPreset> = _wallpaper.asStateFlow()

    // ---------------------------------------------------------------------
    // Chat theme (WhatsApp's conversation colours)
    // ---------------------------------------------------------------------

    private val _chatTheme = MutableStateFlow(
        com.nanu.chat.signalpoc.ui.theme.ChatTheme.fromId(
            prefs.getString(KEY_CHAT_THEME, null)
        )
    )

    /** Selected chat theme, observed by the theme wrapper and Settings. */
    val chatTheme: StateFlow<com.nanu.chat.signalpoc.ui.theme.ChatTheme> =
        _chatTheme.asStateFlow()

    fun setChatTheme(theme: com.nanu.chat.signalpoc.ui.theme.ChatTheme) {
        prefs.edit().putString(KEY_CHAT_THEME, theme.id).apply()
        _chatTheme.value = theme
        // A theme owns the conversation canvas; clear a solid preset so the
        // theme's colour is what shows. Gallery photos still override in the
        // chat itself, matching WhatsApp.
        if (theme != com.nanu.chat.signalpoc.ui.theme.ChatTheme.Default) {
            clearCustomWallpaperFile()
            prefs.edit()
                .putString(KEY_WALLPAPER, WallpaperPreset.Default.id)
                .apply()
            _wallpaper.value = WallpaperPreset.Default
        }
    }

    fun setWallpaper(preset: WallpaperPreset) {
        // Choosing a preset replaces a gallery photo, the way WhatsApp does.
        clearCustomWallpaperFile()
        prefs.edit().putString(KEY_WALLPAPER, preset.id).apply()
        _wallpaper.value = preset
    }

    // ---------------------------------------------------------------------
    // Gallery wallpaper (cropped photo) + AMOLED grade
    // ---------------------------------------------------------------------

    private val _customWallpaper = MutableStateFlow(
        prefs.getString(KEY_CUSTOM_WALLPAPER, null)
            ?.let { java.io.File(it) }
            ?.takeIf { it.isFile }
    )

    /** Cropped photo wallpaper, or null when a colour preset is active. */
    val customWallpaper: StateFlow<java.io.File?> = _customWallpaper.asStateFlow()

    private val _wallpaperAmoled = MutableStateFlow(
        prefs.getBoolean(KEY_WALLPAPER_AMOLED, false)
    )

    /** Whether the photo wallpaper uses the "only lit where coloured" grade. */
    val wallpaperAmoled: StateFlow<Boolean> = _wallpaperAmoled.asStateFlow()

    fun setCustomWallpaper(file: java.io.File, amoled: Boolean) {
        val previous = _customWallpaper.value
        prefs.edit()
            .putString(KEY_CUSTOM_WALLPAPER, file.absolutePath)
            .putBoolean(KEY_WALLPAPER_AMOLED, amoled)
            .apply()
        _wallpaperAmoled.value = amoled
        _customWallpaper.value = file
        if (previous != null && previous.absolutePath != file.absolutePath) {
            runCatching { previous.delete() }
        }
    }

    fun removeCustomWallpaper() {
        clearCustomWallpaperFile()
        prefs.edit()
            .remove(KEY_CUSTOM_WALLPAPER)
            .putBoolean(KEY_WALLPAPER_AMOLED, false)
            .apply()
        _wallpaperAmoled.value = false
        _customWallpaper.value = null
    }

    private fun clearCustomWallpaperFile() {
        _customWallpaper.value?.let { runCatching { it.delete() } }
        _customWallpaper.value = null
        _wallpaperAmoled.value = false
        prefs.edit()
            .remove(KEY_CUSTOM_WALLPAPER)
            .putBoolean(KEY_WALLPAPER_AMOLED, false)
            .apply()
    }

    // ---------------------------------------------------------------------
    // Chat list state (pinned / muted conversations)
    // ---------------------------------------------------------------------

    /**
     * Pinned conversations, mapped to the moment they were pinned so the list
     * can keep WhatsApp's "most recently pinned first" order. Stored as
     * `id=timestamp` pairs in a single string to avoid a database migration for
     * purely local UI state.
     */
    private val _pinnedChats = MutableStateFlow(parsePinned(prefs.getString(KEY_PINNED_CHATS, null)))

    val pinnedChats: StateFlow<Map<Long, Long>> = _pinnedChats.asStateFlow()

    fun setChatPinned(peerId: Long, pinned: Boolean) {
        val next = _pinnedChats.value.toMutableMap()
        if (pinned) next[peerId] = System.currentTimeMillis() else next.remove(peerId)
        _pinnedChats.value = next
        prefs.edit().putString(KEY_PINNED_CHATS, encodePinned(next)).apply()
    }

    private val _mutedChats = MutableStateFlow(
        prefs.getStringSet(KEY_MUTED_CHATS, emptySet()).orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()
    )

    val mutedChats: StateFlow<Set<Long>> = _mutedChats.asStateFlow()

    fun setChatMuted(peerId: Long, muted: Boolean) {
        val next = _mutedChats.value.toMutableSet()
        if (muted) next.add(peerId) else next.remove(peerId)
        _mutedChats.value = next
        prefs.edit().putStringSet(KEY_MUTED_CHATS, next.map { it.toString() }.toSet()).apply()
    }

    fun isChatMuted(peerId: Long): Boolean = peerId in _mutedChats.value

    // ---------------------------------------------------------------------
    // Sticker library (imported once from WhatsApp's on-device folder)
    // ---------------------------------------------------------------------

    /** Lazily created so a cold start never scans storage. */
    val stickerStore: StickerStore by lazy { StickerStore(appContext) }

    // ---------------------------------------------------------------------
    // GIF provider key (optional; enables online search in the GIF tab)
    // ---------------------------------------------------------------------

    fun gifApiKey(): String = prefs.getString(KEY_GIF_API_KEY, "").orEmpty()

    fun setGifApiKey(key: String) {
        prefs.edit().putString(KEY_GIF_API_KEY, key.trim()).apply()
    }

    private fun parsePinned(raw: String?): Map<Long, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(',').mapNotNull { entry ->
            val parts = entry.split('=')
            val id = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val at = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            id to at
        }.toMap()
    }

    private fun encodePinned(map: Map<Long, Long>): String =
        map.entries.joinToString(",") { "${it.key}=${it.value}" }

    /** Application context for file/cache work outside the UI layer. */
    val context: Context get() = appContext

    val api = ApiClient(prefs)

    val signal: SignalManager by lazy { SignalManager(appContext) }

    val chatDb: ChatDatabase by lazy { ChatDatabaseFactory.build(appContext) }

    /**
     * Encrypted backup engine. The checkpoint hook flushes both SQLCipher WALs
     * before the files are copied so the backup is internally consistent.
     */
    val backup: BackupManager by lazy { BackupManager(appContext) { checkpointDatabases() } }

    /** Shared sync loop for every Compose screen. */
    val chatRepository: ChatRepository by lazy { ChatRepository(this) }

    /** One-to-one voice/video calls over WebRTC, signalled on the chat socket. */
    val callManager: CallManager by lazy { CallManager(this) }

    /** Local call history shown in chats and the Calls tab. */
    val callLogStore: CallLogStore by lazy { CallLogStore(appContext, userId()) }

    /** Profile picture cache shared by Settings, the list and the chat header. */
    val avatars: AvatarStore by lazy { AvatarStore(appContext, api) { userId() } }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Conversation currently on screen, and how many activities are started.
     * A push for the open conversation is redundant: the message is already
     * being delivered by the WebSocket, so the notification would just flash
     * over the chat the user is reading.
     */
    @Volatile
    private var activePeerId: Long? = null

    @Volatile
    private var backgroundStopJob: Job? = null

    /** Unread notification count per peer, shown as a number on the notification. */
    private val unreadCounts = mutableMapOf<Long, Int>()

    fun incrementUnread(peerId: Long): Int {
        val n = (unreadCounts[peerId] ?: 0) + 1
        unreadCounts[peerId] = n
        return n
    }

    fun resetUnread(peerId: Long) {
        unreadCounts.remove(peerId)
    }

    fun unreadCount(peerId: Long): Int = unreadCounts[peerId] ?: 0

    @Volatile
    private var startedActivities: Int = 0

    fun setActivePeer(peerId: Long?) {
        activePeerId = peerId
    }

    /** Only clears when the caller still owns the slot, so a new screen wins. */
    fun clearActivePeer(peerId: Long) {
        if (activePeerId == peerId) activePeerId = null
    }

    fun onActivityStarted() {
        startedActivities++
        // Coming back to the foreground: cancel any pending background teardown
        // and re-establish the socket so presence/online state is current.
        if (startedActivities == 1) {
            backgroundStopJob?.cancel()
            backgroundStopJob = null
            scope.launch {
                try {
                    chatRepository.start()
                } catch (e: Exception) {
                    Log.w(TAG, "reconnect on foreground failed", e)
                }
            }
            refreshProfile()
        }
    }

    fun onActivityStopped() {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        // Backgrounded: a notification is the only way to reach the user again,
        // even if the chat screen is still the last thing in the back stack.
        if (startedActivities == 0) {
            activePeerId = null
            // Drop the socket shortly after backgrounding so the server marks
            // the user offline instead of keeping them online while away.
            backgroundStopJob?.cancel()
            backgroundStopJob = scope.launch {
                delay(2000L)
                // An active call still needs the socket (signalling, hangup
                // frames and call-state cleanup on the server).
                if (callManager.isCallActive()) return@launch
                runCatching { chatRepository.stop() }
                    .onFailure { Log.w(TAG, "background socket stop failed", it) }
            }
        }
    }

    /** True when that exact conversation is open and the app is in front. */
    fun isConversationActive(peerId: Long): Boolean =
        startedActivities > 0 && activePeerId == peerId

    /** True while any activity of the app is started (foreground). */
    fun isAppInForeground(): Boolean = startedActivities > 0

    fun userId(): Long = prefs.getLong(KEY_USER_ID, 0L)

    fun username(): String = prefs.getString(KEY_USERNAME, "") ?: ""

    fun hasSession(): Boolean = userId() != 0L && api.hasSession()

    fun deviceId(): String = DeviceIdentity.of(appContext)

    /**
     * Flushes committed pages out of each SQLCipher WAL so a plain file copy
     * captures the full database state.
     */
    fun checkpointDatabases() {
        runCatching {
            chatDb.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
        }.onFailure { Log.w(TAG, "chat db checkpoint failed", it) }
        runCatching { signal.checkpoint() }
            .onFailure { Log.w(TAG, "signal db checkpoint failed", it) }
    }

    fun saveSession(userId: Long, username: String) {
        prefs.edit().putLong(KEY_USER_ID, userId).putString(KEY_USERNAME, username).apply()
    }

    /**
     * Re-sends the current FCM token for the signed-in account.
     *
     * Token registration is best-effort at login and on `onNewToken`, so a
     * device that was offline at either moment would stay silently unreachable.
     * Calling this on every app start (and after login) repairs that without
     * needing a token rotation. Never throws.
     */
    fun syncDeviceToken() {
        if (!hasSession()) return
        try {
            val token = Tasks.await(FirebaseMessaging.getInstance().token, 10, TimeUnit.SECONDS)
            if (!token.isNullOrBlank()) {
                api.registerDeviceToken(token)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "device token sync failed", t)
        }
    }

    /**
     * Caches peer display names so a push notification can name the sender
     * instead of falling back to "User <id>". Refreshed with the peer list.
     */
    fun cachePeerName(peerId: Long, name: String) {
        if (peerId == 0L || name.isBlank()) return
        appContext.getSharedPreferences(PEER_CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("peer_name_$peerId", name)
            .apply()
    }

    /** Last cached display name for a peer, or null before the list loaded. */
    fun peerName(peerId: Long): String? =
        appContext.getSharedPreferences(PEER_CACHE_PREFS, Context.MODE_PRIVATE)
            .getString("peer_name_$peerId", null)
            ?.takeIf { it.isNotBlank() }

    /**
     * Persists the peer list so the conversation list can render while offline
     * or before the first network call completes. Stored separately from the
     * name cache so a partial write never breaks notification naming.
     */
    fun cachePeers(peers: List<Peer>) {
        if (peers.isEmpty()) return
        runCatching {
            val array = org.json.JSONArray()
            peers.forEach { peer ->
                array.put(
                    org.json.JSONObject().apply {
                        put("id", peer.id)
                        put("username", peer.username)
                        put("online", peer.online)
                        peer.lastSeenAt?.let { put("last_seen_at", it) }
                        put("presence_visible", peer.presenceVisible)
                        put("read_receipts", peer.readReceipts)
                    }
                )
            }
            appContext.getSharedPreferences(PEER_CACHE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_PEERS, array.toString())
                .apply()
        }
    }

    /** Peers from the last successful refresh, newest cache first. */
    fun cachedPeers(): List<Peer> = runCatching {
        val raw = appContext.getSharedPreferences(PEER_CACHE_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_PEERS, null) ?: return emptyList()
        val array = org.json.JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val id = entry.optLong("id", 0L)
            if (id == 0L) return@mapNotNull null
            Peer(
                id = id,
                username = entry.optString("username").ifBlank { "User $id" },
                online = false,
                lastSeenAt = entry.optLong("last_seen_at", 0L).takeIf { it > 0L },
                presenceVisible = entry.optBoolean("presence_visible", true),
                readReceipts = entry.optBoolean("read_receipts", true)
            )
        }
    }.getOrDefault(emptyList())

    /**
     * Whether taps, sends and other actions vibrate. Default: on, matching
     * WhatsApp. A few safety-critical cues (reacting to someone's message and
     * arming swipe-to-reply) stay compulsory even when this is off.
     */
    fun vibrationEnabled(): Boolean = prefs.getBoolean(KEY_VIBRATION, true)

    fun setVibrationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATION, enabled).apply()
    }

    private val _privacy = MutableStateFlow(
        PrivacySettings(
            presenceVisible = prefs.getBoolean(KEY_PRESENCE_VISIBLE, true),
            readReceipts = prefs.getBoolean(KEY_READ_RECEIPTS, true),
            isPrimary = prefs.getBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, true)
        )
    )

    /** Account-wide privacy flags and primary-device role, observed by VMs. */
    val privacy: StateFlow<PrivacySettings> = _privacy.asStateFlow()

    private fun refreshPrivacyFlow() {
        _privacy.value = PrivacySettings(
            presenceVisible = prefs.getBoolean(KEY_PRESENCE_VISIBLE, true),
            readReceipts = prefs.getBoolean(KEY_READ_RECEIPTS, true),
            isPrimary = prefs.getBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, true)
        )
    }

    /** Whether this is the first-installed (primary) device for the account. */
    fun isPrimaryDevice(): Boolean = prefs.getBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, true)

    /** Applies the profile payload returned by login / pairing / GET users/me. */
    fun applyMe(me: Me) {
        prefs.edit()
            .putBoolean(KEY_PRESENCE_VISIBLE, me.presenceVisible)
            .putBoolean(KEY_READ_RECEIPTS, me.readReceipts)
            .putBoolean(ApiClient.KEY_IS_PRIMARY_DEVICE, me.isPrimary)
            .apply()
        refreshPrivacyFlow()
    }

    /** Applies an account-wide privacy change pushed from the server. */
    fun applyPrivacyFromServer(presenceVisible: Boolean, readReceipts: Boolean) {
        prefs.edit()
            .putBoolean(KEY_PRESENCE_VISIBLE, presenceVisible)
            .putBoolean(KEY_READ_RECEIPTS, readReceipts)
            .apply()
        refreshPrivacyFlow()
    }

    /** Refreshes privacy flags and the primary-device role from the server. */
    fun refreshProfile() {
        if (!hasSession()) return
        scope.launch {
            runCatching { api.me() }
                .onSuccess { applyMe(it) }
                .onFailure { Log.w(TAG, "profile refresh failed", it) }
        }
    }

    /** Whether this device tells the peer that messages were read. Default: on. */
    fun readReceiptsEnabled(): Boolean = prefs.getBoolean(KEY_READ_RECEIPTS, true)

    fun setReadReceiptsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_READ_RECEIPTS, enabled).apply()
        refreshPrivacyFlow()
        scope.launch {
            runCatching { api.updateReadReceipts(enabled) }
                .onFailure { Log.w(TAG, "read receipt preference sync failed", it) }
        }
    }

    /**
     * Server message ids this device displayed but has not yet acknowledged as
     * read because the network call failed or the process died mid-flight.
     * Persisted so blue ticks are repaired on the next start rather than lost.
     */
    fun readAckPending(): Set<Long> =
        prefs.getStringSet(KEY_READ_ACK_PENDING, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun setReadAckPending(ids: Set<Long>) {
        prefs.edit()
            .putStringSet(KEY_READ_ACK_PENDING, ids.map { it.toString() }.toSet())
            .apply()
    }

    /** Whether this device shares its online/last-seen status. Default: on. */
    fun presenceVisible(): Boolean = prefs.getBoolean(KEY_PRESENCE_VISIBLE, true)

    fun setPresenceVisible(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRESENCE_VISIBLE, enabled).apply()
        refreshPrivacyFlow()
        // Sync with server; the server broadcasts privacy_updated to both sides.
        scope.launch {
            runCatching { api.updatePresenceVisibility(enabled) }
                .onFailure { Log.w(TAG, "presence preference sync failed", it) }
        }
    }

    /**
     * Whether photos sent from this device keep WhatsApp's "HD" quality by
     * default. The chat composer and the camera both read this.
     */
    fun hdPhotosByDefault(): Boolean = prefs.getBoolean(KEY_PHOTO_HD, false)

    fun setHdPhotosByDefault(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PHOTO_HD, enabled).apply()
    }

    // ---------------------------------------------------------------------
    // Media auto-download (Storage and data > Media auto-download)
    // ---------------------------------------------------------------------

    /**
     * Whether incoming media may be fetched automatically on Wi-Fi. All three
     * network switches start off, matching the owner's "default all off" rule:
     * media is only downloaded when the user taps it until they opt in.
     */
    fun autoDownloadOnWifi(): Boolean = prefs.getBoolean(KEY_MEDIA_AUTO_WIFI, false)

    fun setAutoDownloadOnWifi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEDIA_AUTO_WIFI, enabled).apply()
    }

    fun autoDownloadOnMobile(): Boolean = prefs.getBoolean(KEY_MEDIA_AUTO_MOBILE, false)

    fun setAutoDownloadOnMobile(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEDIA_AUTO_MOBILE, enabled).apply()
    }

    fun autoDownloadOnRoaming(): Boolean = prefs.getBoolean(KEY_MEDIA_AUTO_ROAMING, false)

    fun setAutoDownloadOnRoaming(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEDIA_AUTO_ROAMING, enabled).apply()
    }

    /**
     * Whether the current connection permits an automatic media download. The
     * chat screen consults this before fetching a received photo/voice note.
     */
    fun shouldAutoDownloadMedia(): Boolean = MediaAutoDownload.allowed(
        appContext,
        autoDownloadOnWifi(),
        autoDownloadOnMobile(),
        autoDownloadOnRoaming()
    )

    /**
     * Sound used for message notifications, as a content:// or file:// URI from
     * the system ringtone picker. Null means the platform default tone.
     */
    fun notificationTone(): String? =
        prefs.getString(KEY_NOTIFICATION_TONE, null)?.takeIf { it.isNotBlank() }

    fun setNotificationTone(uri: String?) {
        prefs.edit().apply {
            if (uri.isNullOrBlank()) remove(KEY_NOTIFICATION_TONE) else putString(KEY_NOTIFICATION_TONE, uri)
        }.apply()
    }

    /**
     * Notification channels are immutable once created, so a custom tone gets
     * its own channel id. The default tone keeps the original "messages" id.
     */
    fun notificationChannelId(): String {
        val tone = notificationTone() ?: return CHANNEL_DEFAULT
        return "messages_" + Integer.toHexString(tone.hashCode())
    }

    // ---------------------------------------------------------------------
    // App lock
    // ---------------------------------------------------------------------

    /**
     * App lock gates the whole app, like WhatsApp's App lock. It is independent
     * of the chat list: there is no per-chat lock, and unlocking once keeps the
     * app open until the configured timeout elapses in the background.
     */
    private val _appLockEnabled = MutableStateFlow(prefs.getBoolean(KEY_APP_LOCK_ENABLED, false))
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

    private val _appLockTimeoutMs = MutableStateFlow(
        prefs.getLong(KEY_APP_LOCK_TIMEOUT_MS, APP_LOCK_TIMEOUT_IMMEDIATE)
    )
    val appLockTimeoutMs: StateFlow<Long> = _appLockTimeoutMs.asStateFlow()

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply()
        _appLockEnabled.value = enabled
        // Turning the lock off must not leave a locked overlay behind.
        if (!enabled) _appLocked.value = false
    }

    fun setAppLockTimeout(timeoutMs: Long) {
        val safe = if (timeoutMs >= APP_LOCK_TIMEOUT_ONE_MINUTE) {
            APP_LOCK_TIMEOUT_ONE_MINUTE
        } else {
            APP_LOCK_TIMEOUT_IMMEDIATE
        }
        prefs.edit().putLong(KEY_APP_LOCK_TIMEOUT_MS, safe).apply()
        _appLockTimeoutMs.value = safe
    }

    /**
     * Whether the app is currently showing the lock overlay. It lives here, not
     * in the activity, so a rotation keeps the app locked instead of briefly
     * revealing the conversation list while the activity is recreated.
     */
    private val _appLocked = MutableStateFlow(false)
    val appLocked: StateFlow<Boolean> = _appLocked.asStateFlow()

    fun setAppLocked(locked: Boolean) {
        if (locked && !_appLockEnabled.value) return
        _appLocked.value = locked
    }

    // Expose the scope for ChatRepository
    internal val ioScope = scope
    /**
     * Cursor for delete-for-everyone tombstones. Forward sync only sees IDs above
     * the local high-water mark, so old deletions are repaired separately.
     */
    fun deletionsSyncedAt(): Long = prefs.getLong(KEY_DELETIONS_SYNCED_AT, 0L)

    fun setDeletionsSyncedAt(timestamp: Long) {
        prefs.edit().putLong(KEY_DELETIONS_SYNCED_AT, timestamp).apply()
    }

    /**
     * Highest server message ID this device has fully handled (stored or
     * deliberately skipped). Persisting it separately from the message table
     * is essential: a message we cannot decrypt is never stored, so
     * `MAX(server_id)` would stay behind it and every sync would retry the
     * same undecryptable message forever, blocking all newer messages.
     */
    fun syncCursor(): Long = prefs.getLong(KEY_SYNC_CURSOR, 0L)

    fun setSyncCursor(serverId: Long) {
        prefs.edit().putLong(KEY_SYNC_CURSOR, serverId).apply()
    }

    /** Per-target high-water mark of the history backfill sweep. */
    fun historyBackfillCursor(deviceId: String): Long =
        prefs.getLong("$KEY_HISTORY_BACKFILL_PREFIX$deviceId", 0L)

    fun setHistoryBackfillCursor(deviceId: String, serverId: Long) {
        prefs.edit().putLong("$KEY_HISTORY_BACKFILL_PREFIX$deviceId", serverId).apply()
    }

    /**
     * Own-account device IDs this installation has already established Signal
     * sessions with. A newly linked or re-linked sibling is absent here, which
     * tells the history backfill to drop any stale local session and let a
     * fresh PreKey session be negotiated instead of encrypting against keys
     * from a previous installation of that device.
     */
    fun knownLinkedDeviceIds(): Set<String> =
        prefs.getStringSet(KEY_KNOWN_LINKED_DEVICES, emptySet())?.toSet() ?: emptySet()

    fun rememberLinkedDeviceIds(ids: Set<String>) {
        if (ids.isEmpty()) return
        prefs.edit()
            .putStringSet(KEY_KNOWN_LINKED_DEVICES, knownLinkedDeviceIds() + ids)
            .apply()
    }

    /**
     * Forgets which siblings this installation has a session with, so the
     * next backfill re-negotiates fresh PreKey sessions. Called after a
     * sign-in/link because the account's device set may have changed.
     */
    fun forgetLinkedDeviceKnowledge() {
        prefs.edit().remove(KEY_KNOWN_LINKED_DEVICES).apply()
    }

    /** When this device last completed a full history-envelope sweep. */
    fun historySweptAt(): Long = prefs.getLong(KEY_HISTORY_SWEPT_AT, 0L)

    fun setHistorySweptAt(timestamp: Long) {
        prefs.edit().putLong(KEY_HISTORY_SWEPT_AT, timestamp).apply()
    }

    /** Durable storage for undecryptable-envelope message IDs. */
    fun envelopeRepairStorage(): EnvelopeRepairStorage =
        SharedPrefsEnvelopeRepairStorage(prefs, KEY_ENVELOPE_REPAIR_IDS)

    /** Persisted cursor for the paged historic-envelope recovery sweep. */
    fun historicSweepCursor(): Long = prefs.getLong(KEY_HISTORIC_SWEEP_CURSOR, 0L)

    fun setHistoricSweepCursor(serverId: Long) {
        prefs.edit().putLong(KEY_HISTORIC_SWEEP_CURSOR, serverId).apply()
    }

    /** When the last full historic sweep reached the end of the account history. */
    fun historicSweepCompletedAt(): Long = prefs.getLong(KEY_HISTORIC_SWEEP_COMPLETED_AT, 0L)

    fun setHistoricSweepCompletedAt(timestamp: Long) {
        prefs.edit().putLong(KEY_HISTORIC_SWEEP_COMPLETED_AT, timestamp).apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(ApiClient.KEY_ACCESS_TOKEN)
            .remove(ApiClient.KEY_REFRESH_TOKEN)
            .remove(KEY_SYNC_CURSOR)
            .remove(KEY_DELETIONS_SYNCED_AT)
            .remove(KEY_HISTORY_SWEPT_AT)
            .remove(KEY_ENVELOPE_REPAIR_IDS)
            .remove(KEY_HISTORIC_SWEEP_CURSOR)
            .remove(KEY_HISTORIC_SWEEP_COMPLETED_AT)
            .remove(KEY_KNOWN_LINKED_DEVICES)
            .remove(ApiClient.KEY_IS_PRIMARY_DEVICE)
            .remove(KEY_PRESENCE_VISIBLE)
            .remove(KEY_READ_RECEIPTS)
            .apply()
        refreshPrivacyFlow()
        // A signed-out installation must not keep the account's backup key.
        runCatching { backup.clearCachedKey() }
        // Do not leak one account's peer list into the next account's offline
        // view.
        appContext.getSharedPreferences(PEER_CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    /**
     * Clears any pending notifications for a specific peer when the chat screen opens.
     */
    fun clearChatNotifications(peerId: Long) {
        resetUnread(peerId)
        // Raise the per-chat seen floor to the newest inbound message stored
        // for this peer before cancelling, so a delayed FCM/WS push for an
        // already-displayed message cannot re-post the banner after we clear it.
        runCatching {
            val maxId = chatDb.messageDao().maxInboundServerIdForPeer(peerId)
            com.nanu.chat.signalpoc.fcm.MessageNotifier.markSeen(
                appContext,
                peerId,
                maxId
            )
        }.onFailure { Log.w(TAG, "seen floor update failed for $peerId", it) }
        // The preview lines are only meaningful while the banner is visible.
        com.nanu.chat.signalpoc.fcm.MessageNotifier.clearHistory(appContext, peerId)
        scope.launch {
            try {
                val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                notificationManager.cancel(peerId.toInt())
            } catch (e: Exception) {
                Log.w(TAG, "clearChatNotifications failed for $peerId", e)
            }
        }
    }

    companion object {
        private const val TAG = "AppContainer"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"

        /** Shared with [com.nanu.chat.signalpoc.fcm.NanuFirebaseMessagingService]. */
        const val PEER_CACHE_PREFS = "nanu_chat_cache"
        private const val KEY_CACHED_PEERS = "cached_peers"
        /** Shared prefs file; read by [com.nanu.chat.signalpoc.ui.component.WaHaptics]. */
        const val SESSION_PREFS = "nanuchat_session"
        const val KEY_VIBRATION = "vibration_enabled"
        const val KEY_READ_RECEIPTS = "read_receipts_enabled"
        private const val KEY_READ_ACK_PENDING = "read_ack_pending_ids"
        const val KEY_PRESENCE_VISIBLE = "presence_visible"
        const val KEY_PHOTO_HD = "photo_hd_default"
        private const val KEY_MEDIA_AUTO_WIFI = "media_auto_wifi"
        private const val KEY_MEDIA_AUTO_MOBILE = "media_auto_mobile"
        private const val KEY_MEDIA_AUTO_ROAMING = "media_auto_roaming"
        const val KEY_NOTIFICATION_TONE = "notification_tone"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_APP_LOCK_TIMEOUT_MS = "app_lock_timeout_ms"
        /** Lock the moment the app leaves the foreground. */
        const val APP_LOCK_TIMEOUT_IMMEDIATE = 0L
        /** Keep the app open for one minute after leaving the foreground. */
        const val APP_LOCK_TIMEOUT_ONE_MINUTE = 60_000L
        /** Default notification channel, shared with the FCM service. */
        const val CHANNEL_DEFAULT = "messages"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CHAT_THEME = "chat_theme"
        private const val KEY_WALLPAPER = "chat_wallpaper"
        private const val KEY_CUSTOM_WALLPAPER = "chat_wallpaper_photo"
        private const val KEY_WALLPAPER_AMOLED = "chat_wallpaper_amoled"
        private const val KEY_PINNED_CHATS = "pinned_chats"
        private const val KEY_MUTED_CHATS = "muted_chats"
        private const val KEY_GIF_API_KEY = "gif_api_key"
        private const val KEY_DELETIONS_SYNCED_AT = "deletions_synced_at"
        private const val KEY_SYNC_CURSOR = "sync_cursor_server_id"
        private const val KEY_HISTORY_SWEPT_AT = "history_swept_at"
        private const val KEY_HISTORY_BACKFILL_PREFIX = "history_backfill_"
        private const val KEY_ENVELOPE_REPAIR_IDS = "envelope_repair_ids"
        private const val KEY_HISTORIC_SWEEP_CURSOR = "historic_sweep_cursor"
        private const val KEY_HISTORIC_SWEEP_COMPLETED_AT = "historic_sweep_completed_at"
        private const val KEY_KNOWN_LINKED_DEVICES = "known_linked_devices"
    }
}
