package com.nanu.chat.signalpoc.fcm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.nanu.chat.signalpoc.AppContainer
import com.nanu.chat.signalpoc.NanuChatApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver that handles the inline reply action from the rich
 * notification. The typed text arrives via RemoteInput; we then send it as a
 * normal chat message through the existing repository and dismiss the notification.
 */
class NotificationReplyReceiver : BroadcastReceiver() {

    companion object {
        const val TAG = "NanuReply"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NanuFirebaseMessagingService.ACTION_REPLY) return

        val peerId = intent.getLongExtra(NanuFirebaseMessagingService.EXTRA_PEER_ID, 0L)
        if (peerId == 0L) {
            Log.w(TAG, "reply received without peer_id")
            return
        }

        val results = RemoteInput.getResultsFromIntent(intent)
        val replyText = results?.getCharSequence(NanuFirebaseMessagingService.KEY_REPLY)?.toString()?.trim()
        if (replyText.isNullOrBlank()) {
            Log.d(TAG, "empty reply; dismissing notification")
            dismissNotification(context, peerId)
            return
        }

        // Never log the reply text: it is message plaintext.
        Log.d(TAG, "inline reply received for peer $peerId")

        // Cancel the notification so the user doesn't see the same message twice.
        dismissNotification(context, peerId)

        // Fire-and-forget send via the shared repository. The message will be
        // encrypted and uploaded; a delivery ACK will arrive later via FCM or
        // the live socket.
        val app = context.applicationContext as? NanuChatApp
        app?.let { application ->
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    application.container.chatRepository.send(peerId, replyText, null)
                }.onFailure { e ->
                    Log.e(TAG, "inline reply send failed", e)
                }
            }
        }
    }

    private fun dismissNotification(context: Context, peerId: Long) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(peerId.toInt())
        // Also clear the unread count for this peer so the badge updates.
        runCatching {
            val app = context.applicationContext as? NanuChatApp
            app?.container?.clearChatNotifications(peerId)
        }
    }
}