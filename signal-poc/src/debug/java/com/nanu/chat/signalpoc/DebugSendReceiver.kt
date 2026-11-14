package com.nanu.chat.signalpoc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import com.nanu.chat.signalpoc.data.ChatMessageEntity
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Debug-only helper used by the MVP verification scripts. It sends an E2EE
 * message as the currently signed-in account so a second app instance can be
 * tested while staying in the foreground.
 *
 *   adb shell am broadcast -a com.nanu.chat.signalpoc.DEBUG_SEND \
 *       --es text "hello" --el peer_id 2 \
 *       -n com.nanu.chat.signalpoc/.DebugSendReceiver
 */
class DebugSendReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        val peerId = intent.getLongExtra("peer_id", 0L)
        if (peerId == 0L) return

        val container = (context.applicationContext as NanuChatApp).container
        val pendingResult = goAsync()

        Executors.newSingleThreadExecutor().execute {
            try {
                val dao = container.chatDb.messageDao()
                val clientId = UUID.randomUUID().toString()
                dao.insert(
                    ChatMessageEntity(
                        serverId = null,
                        clientId = clientId,
                        peerId = peerId,
                        body = text,
                        outgoing = true,
                        timestamp = System.currentTimeMillis() / 1000,
                        status = "pending"
                    )
                )
                val ciphertext = container.signal.encrypt(peerId, text, container.api)
                val sent = container.api.sendMessage(
                    peerId,
                    Base64.encodeToString(ciphertext, Base64.NO_WRAP),
                    clientId
                )
                dao.findByClientId(clientId)?.let { dao.markSent(it.id, sent.id, sent.timestamp) }
                Log.i("DebugSend", "sent $clientId as server id ${sent.id}")
            } catch (e: Exception) {
                Log.e("DebugSend", "send failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
