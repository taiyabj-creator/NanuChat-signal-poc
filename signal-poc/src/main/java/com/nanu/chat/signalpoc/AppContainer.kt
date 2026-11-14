package com.nanu.chat.signalpoc

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.nanu.chat.signalpoc.crypto.SignalManager
import com.nanu.chat.signalpoc.data.ChatDatabase
import com.nanu.chat.signalpoc.data.ChatDatabaseFactory
import com.nanu.chat.signalpoc.data.ChatRepository
import com.nanu.chat.signalpoc.net.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Minimal dependency container. Everything expensive (SQLCipher, libsignal,
 * Room) is created lazily on the background executor, never on the main thread.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val prefs: SharedPreferences =
        appContext.getSharedPreferences("nanuchat_session", Context.MODE_PRIVATE)

    val api = ApiClient(prefs)

    val signal: SignalManager by lazy { SignalManager(appContext) }

    val chatDb: ChatDatabase by lazy { ChatDatabaseFactory.build(appContext) }

    /** Shared sync loop for every Compose screen. */
    val chatRepository: ChatRepository by lazy { ChatRepository(this) }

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
    }

    fun onActivityStopped() {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        // Backgrounded: a notification is the only way to reach the user again,
        // even if the chat screen is still the last thing in the back stack.
        if (startedActivities == 0) activePeerId = null
    }

    /** True when that exact conversation is open and the app is in front. */
    fun isConversationActive(peerId: Long): Boolean =
        startedActivities > 0 && activePeerId == peerId

    fun userId(): Long = prefs.getLong(KEY_USER_ID, 0L)

    fun username(): String = prefs.getString(KEY_USERNAME, "") ?: ""

    fun hasSession(): Boolean = userId() != 0L && api.hasSession()

    fun deviceId(): String =
        Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "unknown-device"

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

    /** Whether this device tells the peer that messages were read. Default: on. */
    fun readReceiptsEnabled(): Boolean = prefs.getBoolean(KEY_READ_RECEIPTS, true)

    fun setReadReceiptsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_READ_RECEIPTS, enabled).apply()
    }

    /** Whether this device shares its online/last-seen status. Default: on. */
    fun presenceVisible(): Boolean = prefs.getBoolean(KEY_PRESENCE_VISIBLE, true)

    fun setPresenceVisible(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRESENCE_VISIBLE, enabled).apply()
        // Sync with server
        scope.launch { api.updatePresenceVisibility(enabled) }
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

    fun clearSession() {
        prefs.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(ApiClient.KEY_ACCESS_TOKEN)
            .remove(ApiClient.KEY_REFRESH_TOKEN)
            .apply()
    }

    companion object {
        private const val TAG = "AppContainer"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"

        /** Shared with [com.nanu.chat.signalpoc.fcm.NanuFirebaseMessagingService]. */
        const val PEER_CACHE_PREFS = "nanu_chat_cache"
        const val KEY_READ_RECEIPTS = "read_receipts_enabled"
        const val KEY_PRESENCE_VISIBLE = "presence_visible"
        private const val KEY_DELETIONS_SYNCED_AT = "deletions_synced_at"
    }
}
