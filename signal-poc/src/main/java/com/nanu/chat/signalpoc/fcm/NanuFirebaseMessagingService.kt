package com.nanu.chat.signalpoc.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.nanu.chat.signalpoc.MainActivity
import com.nanu.chat.signalpoc.R
import com.nanu.chat.signalpoc.data.AttachmentEnvelope
import com.nanu.chat.signalpoc.net.ApiClient
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.NanuChatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * FCM service that handles:
 * 1. Token registration on token refresh (onNewToken)
 * 2. Data-only message handling in background/foreground (onMessageReceived)
 *
 * The payload carries identifiers only (type, message_id, sender_id). No plaintext
 * ever travels through FCM. The app fetches and decrypts the ciphertext via the
 * authenticated REST API when the notification is tapped.
 */
class NanuFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        const val TAG = "NanuFCM"
        const val CHANNEL_ID = "messages"
        const val CHANNEL_NAME = "Messages"
        const val CHANNEL_DESC = "New message notifications"
        /** Action fired when the user taps the inline reply in the notification. */
        const val ACTION_REPLY = "com.nanu.chat.signalpoc.NOTIFICATION_REPLY"
        /** Extra carrying the peer id for the reply. */
        const val EXTRA_PEER_ID = "peer_id"
        /** RemoteInput key for the reply text. */
        const val KEY_REPLY = "reply_text"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed, registering with backend")
        CoroutineScope(Dispatchers.IO).launch {
            registerTokenWithBackend(token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        // Data-only payload from FCM
        val data = remoteMessage.data
        if (data.isEmpty()) {
            Log.w(TAG, "Received FCM message with empty data")
            return
        }

        val type = data["type"]
        val messageId = data["message_id"]
        val senderId = data["sender_id"]

        Log.d(TAG, "FCM data message received: type=$type, message_id=$messageId, sender_id=$senderId")

        when (type) {
            "new_message" -> {
                val peerId = senderId?.toLongOrNull()
                if (peerId == null) {
                    Log.w(TAG, "new_message without a usable sender_id")
                    return
                }
                val app = applicationContext as? NanuChatApp ?: return
                // The open conversation already receives this message over the
                // WebSocket; a banner on top of it is noise, not a signal.
                if (app.container.isConversationActive(peerId)) {
                    Log.d(TAG, "suppressed notification: conversation $peerId is open")
                    return
                }
                val deliveredId = messageId?.toLongOrNull()
                if (deliveredId != null &&
                    MessageNotifier.isSeen(applicationContext, peerId, deliveredId)
                ) {
                    Log.d(TAG, "suppressed notification: message $deliveredId already seen")
                    return
                }
                CoroutineScope(Dispatchers.IO).launch {
                    // Double tick semantics: the message reached this device the
                    // moment the push arrived, so acknowledge delivery now
                    // instead of waiting for the app (and the chat) to be
                    // opened. The server ignores sender/unknown/already-
                    // delivered ids, so repeating this is safe.
                    if (deliveredId != null) {
                        runCatching {
                            app.container.api.ackDelivered(listOf(deliveredId))
                        }.onFailure {
                            Log.w(TAG, "delivery ack from push failed for $deliveredId", it)
                        }
                    }
                    val dao = app.container.chatDb.messageDao()
                    var row = deliveredId?.let { id ->
                        runCatching { dao.findByServerId(id) }.getOrNull()
                    }
                    if (row == null) {
                        // Pull and store the message while the push is still
                        // being handled, so the notification can show the real
                        // text (or media caption) instead of a placeholder and
                        // opening the notification already has the message.
                        runCatching {
                            app.container.chatRepository.prefetchOnPush(force = true)
                        }.onFailure { Log.w(TAG, "push prefetch failed", it) }
                        row = deliveredId?.let { id ->
                            runCatching { dao.findByServerId(id) }.getOrNull()
                        }
                    }
                    if (app.container.isConversationActive(peerId)) {
                        Log.d(TAG, "suppressed notification after prefetch: conversation $peerId is open")
                        return@launch
                    }
                    if (row?.readAt != null) {
                        Log.d(TAG, "suppressed notification: message $deliveredId already read")
                        return@launch
                    }
                    if (deliveredId != null &&
                        MessageNotifier.isSeen(applicationContext, peerId, deliveredId)
                    ) {
                        Log.d(TAG, "suppressed notification after prefetch: message $deliveredId already seen")
                        return@launch
                    }
                    val preview = row
                        ?.let { AttachmentEnvelope.preview(it.body) }
                        ?.takeIf { it.isNotBlank() }
                    val mediaKind = data["media_kind"].orEmpty()
                    val fallback = mediaKindTitleAndBody(
                        mediaKind,
                        app.container.unreadCount(peerId) + 1
                    ).second
                    MessageNotifier.showMessage(
                        context = applicationContext,
                        peerId = peerId,
                        senderName = getSenderName(peerId),
                        body = preview ?: fallback,
                        messageId = deliveredId,
                        isFallback = preview == null
                    )
                }
            }
            "reaction" -> {
                val peerId = senderId?.toLongOrNull() ?: return
                val app = applicationContext as? NanuChatApp
                if (app != null && app.container.isConversationActive(peerId)) {
                    Log.d(TAG, "suppressed reaction notification: conversation $peerId is open")
                    return
                }
                val emoji = data["emoji"].orEmpty()
                val msgId = messageId?.toLongOrNull()
                val isPhoto = msgId?.let { mid ->
                    runCatching {
                        app?.container?.chatDb?.messageDao()?.findByServerId(mid)?.attachmentId != null
                    }.getOrDefault(false)
                } ?: false
                val body = if (emoji.isNotBlank()) {
                    "$emoji reacted to your ${if (isPhoto) "photo" else "message"}"
                } else {
                    "Reacted to your ${if (isPhoto) "photo" else "message"}"
                }
                showNotification(peerId, getSenderName(peerId), body, 1)
            }
            "call_incoming" -> {
                val callId = data["call_id"].orEmpty()
                val fromId = senderId?.toLongOrNull()
                if (callId.isEmpty() || fromId == null) {
                    Log.w(TAG, "call_incoming without usable call_id/sender_id")
                    return
                }
                val app = applicationContext as? NanuChatApp ?: return
                if (!app.container.api.hasSession()) return
                val video = data["video"] == "true"
                app.container.callManager.onPushIncoming(callId, fromId, video)
                // The SDP offer is delivered over the WebSocket; reconnect so
                // the server replays the still-ringing call to this device.
                app.container.chatRepository.start()
            }
            else -> Log.w(TAG, "Unknown FCM message type: $type")
        }
    }

    private fun registerTokenWithBackend(token: String) {
        try {
            val app = applicationContext as NanuChatApp
            val apiClient = app.container.api
            if (apiClient.registerDeviceToken(token)) {
                Log.d(TAG, "FCM token registered successfully")
            } else {
                // Expected on first launch: no server/session yet. The token is
                // re-sent by AppContainer.syncDeviceToken after sign-in.
                Log.d(TAG, "FCM token registration deferred until sign-in")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register FCM token", e)
        }
    }

    /** Legacy notification for reactions and fallback. */
    private fun showNotification(peerId: Long, title: String, body: String, count: Int = 1) {
        val channelId = createNotificationChannel()

        val notifId = peerId.toInt()

        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("open_conversation", true)
            putExtra("peer_id", peerId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent: PendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.getActivity(
                this,
                notifId,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            PendingIntent.getActivity(
                this,
                notifId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        val senderName = getSenderName(peerId)

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(senderName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setNumber(count)
            .apply {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    notificationToneUri()?.let { setSound(it) }
                }
            }
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notifId, notification)
    }

    /** The tone chosen in Settings, or null for the platform default. */
    private fun notificationToneUri(): android.net.Uri? =
        runCatching {
            val container = (applicationContext as? NanuChatApp)?.container
                ?: return null
            container.notificationTone()?.let { android.net.Uri.parse(it) }
        }.getOrNull()

    /**
     * Creates (or returns) the message channel for the selected tone and
     * returns its id. A channel's sound is fixed after creation, so a custom
     * tone lives on its own channel id rather than mutating "messages".
     */
    private fun createNotificationChannel(): String {
        val container = (applicationContext as? NanuChatApp)?.container
        val channelId = container?.notificationChannelId() ?: CHANNEL_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESC
                // Ensure sound/vibration for messages
                enableVibration(true)
                setShowBadge(true)
                val tone = container?.notificationTone()
                if (tone != null) {
                    runCatching {
                        setSound(
                            android.net.Uri.parse(tone),
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    }
                }
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
        return channelId
    }

    private fun getSenderName(senderId: Long): String {
        // Names are cached by ChatRepository when the peer list refreshes, so
        // the notification can name the sender instead of showing an id.
        val prefs = getSharedPreferences(AppContainer.PEER_CACHE_PREFS, Context.MODE_PRIVATE)
        val key = "peer_name_$senderId"
        val cached = prefs.getString(key, null)
        if (cached != null && cached.isNotBlank()) {
            return cached
        }
        return "User $senderId"
    }

    /** Returns the notification title and body for a given media kind and count. */
    private fun mediaKindTitleAndBody(mediaKind: String, count: Int): Pair<String, String> = when (mediaKind) {
        "photo"     -> if (count > 1) "New message" to "$count photos" else "New message" to "Photo"
        "video"     -> if (count > 1) "New message" to "$count videos" else "New message" to "Video"
        "video_note" -> if (count > 1) "New message" to "$count videos" else "New message" to "Video note"
        "voice"     -> if (count > 1) "New message" to "$count voice messages" else "New message" to "Voice message"
        "audio"     -> if (count > 1) "New message" to "$count audio files" else "New message" to "Audio"
        "sticker"   -> if (count > 1) "New message" to "$count stickers" else "New message" to "Sticker"
        "gif"       -> if (count > 1) "New message" to "$count GIFs" else "New message" to "GIF"
        "document"  -> if (count > 1) "New message" to "$count documents" else "New message" to "Document"
        else        -> if (count > 1) "New message" to "$count new messages" else "New message" to "New message"
    }
}
