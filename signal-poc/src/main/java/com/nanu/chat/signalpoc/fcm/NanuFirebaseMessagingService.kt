package com.nanu.chat.signalpoc.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.nanu.chat.signalpoc.MainActivity
import com.nanu.chat.signalpoc.R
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
                // The open conversation already receives this message over the
                // WebSocket; a banner on top of it is noise, not a signal.
                val app = applicationContext as? NanuChatApp
                if (app != null && app.container.isConversationActive(peerId)) {
                    Log.d(TAG, "suppressed notification: conversation $peerId is open")
                    return
                }
                messageId?.let { mid -> showNotification(mid, peerId.toString()) }
            }
            else -> Log.w(TAG, "Unknown FCM message type: $type")
        }
    }

    private fun registerTokenWithBackend(token: String) {
        try {
            val app = applicationContext as NanuChatApp
            val apiClient = app.container.api
            apiClient.registerDeviceToken(token)
            Log.d(TAG, "FCM token registered successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register FCM token", e)
        }
    }

    private fun showNotification(messageId: String, senderId: String) {
        createNotificationChannel()

        val peerId = senderId.toLongOrNull() ?: return
        val notifId = messageId.toLongOrNull()?.toInt() ?: peerId.hashCode()

        // Build the intent to open the conversation
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("open_conversation", true)
            putExtra("peer_id", peerId)
            putExtra("message_id", notifId.toLong())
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

        // Get sender name (from peers or use ID)
        val senderName = getSenderName(peerId)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(senderName)
            .setContentText("New message")
            .setStyle(NotificationCompat.BigTextStyle().bigText("New message"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notifId, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESC
                // Ensure sound/vibration for messages
                enableVibration(true)
                setShowBadge(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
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
}