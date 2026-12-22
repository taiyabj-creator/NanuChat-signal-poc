package com.nanu.chat.signalpoc.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.nanu.chat.signalpoc.MainActivity
import com.nanu.chat.signalpoc.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the message notification used for every incoming message, whether it
 * arrived over FCM while the app was dead or over the WebSocket while the app
 * was alive but in the background.
 *
 * Keeping one builder here means the two delivery paths produce identical
 * notifications (same channel, sound, inline reply and deep link) and share the
 * same notification id (the peer id), so a message delivered twice only replaces
 * itself instead of stacking.
 *
 * The last few messages per chat are persisted so the expanded notification
 * lists a short conversation (like WhatsApp) instead of a single line, even
 * when the app process was killed between pushes.
 */
object MessageNotifier {

    const val CHANNEL_ID = "messages"
    const val CHANNEL_NAME = "Messages"
    const val CHANNEL_DESC = "New message notifications"

    private const val HISTORY_PREFS = "nanuchat_notification_history"
    private const val MAX_HISTORY = 8
    /** How many messages the expanded view shows, matching WhatsApp. */
    private const val SHOWN_LINES = 6

    fun channelId(context: Context): String {
        val container = (context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp)?.container
        return container?.notificationChannelId() ?: CHANNEL_ID
    }

    /** Creates (or returns) the message channel for the selected tone. */
    fun ensureChannel(context: Context): String {
        val container = (context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp)?.container
        val id = container?.notificationChannelId() ?: CHANNEL_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(id, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_DESC
                enableVibration(true)
                setShowBadge(true)
                container?.notificationTone()?.let { tone ->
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
            manager.createNotificationChannel(channel)
        }
        return id
    }

    /**
     * Posts a message notification with a short conversation preview, inline
     * reply and a deep link straight into the chat.
     *
     * @param messageId server id when known. The WebSocket and FCM delivery
     *   paths both call this for the same message; the first one records the
     *   entry and alerts, the second one is ignored (or silently upgrades a
     *   coarse media fallback to the decrypted caption).
     */
    @Synchronized
    fun showMessage(
        context: Context,
        peerId: Long,
        senderName: String,
        body: String,
        messageId: Long? = null,
        isFallback: Boolean = false
    ) {
        // Messages at or below the per-chat seen floor were already read in the
        // conversation. A delayed FCM/WS delivery for them must never resurrect
        // a banner after the chat was opened.
        if (messageId != null && messageId <= seenFloor(context, peerId)) return
        val channelId = ensureChannel(context)
        val notifId = peerId.toInt()

        val recorded = recordEntry(context, peerId, senderName, body, messageId, isFallback)
        if (!recorded.isNew && !recorded.isReplacement) return
        val entries = recorded.entries
        val container = (context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp)
            ?.container
        val count = if (recorded.isNew) {
            container?.incrementUnread(peerId) ?: 1
        } else {
            container?.unreadCount(peerId)?.coerceAtLeast(1) ?: 1
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("open_conversation", true)
            putExtra("peer_id", peerId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent: PendingIntent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.getActivity(
                    context,
                    notifId,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                PendingIntent.getActivity(context, notifId, intent, PendingIntent.FLAG_UPDATE_CURRENT)
            }

        val replyLabel = context.resources.getString(R.string.reply_action_label)
        val remoteInput = RemoteInput.Builder(NanuFirebaseMessagingService.KEY_REPLY)
            .setLabel(replyLabel)
            .build()
        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            putExtra(NanuFirebaseMessagingService.EXTRA_PEER_ID, peerId)
            action = NanuFirebaseMessagingService.ACTION_REPLY
        }
        val replyPendingIntent: PendingIntent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.getBroadcast(
                    context,
                    notifId,
                    replyIntent,
                    // RemoteInput requires a MUTABLE PendingIntent on Android 12+.
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                PendingIntent.getBroadcast(context, notifId, replyIntent, PendingIntent.FLAG_UPDATE_CURRENT)
            }
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_reply_24,
            replyLabel,
            replyPendingIntent
        ).addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .build()

        val me = Person.Builder().setName("You").build()
        // A single message uses BigTextStyle so a long message can always be
        // pulled down to read in full. Once there is a conversation, the
        // MessagingStyle expanded layout shows the recent messages, like
        // WhatsApp.
        val latestText = entries.lastOrNull()?.text ?: body
        // A single message, or a long latest message, uses BigTextStyle so it
        // can always be pulled down to read in full. A short conversation uses
        // MessagingStyle so the expanded layout lists the recent messages.
        val usesBigText = entries.size <= 1 ||
            latestText.length > 120 ||
            latestText.contains('\n')
        val style: NotificationCompat.Style = if (usesBigText) {
            NotificationCompat.BigTextStyle().bigText(latestText)
        } else {
            val messaging = NotificationCompat.MessagingStyle(me)
                .setGroupConversation(false)
            entries.takeLast(SHOWN_LINES).forEach { entry ->
                messaging.addMessage(
                    entry.text,
                    entry.at,
                    Person.Builder().setName(entry.sender).build()
                )
            }
            messaging
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(senderName)
            .setContentText(latestText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setNumber(count)
            .setOnlyAlertOnce(recorded.isReplacement)
            .addAction(replyAction)
            .setStyle(style)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            (context.applicationContext as? com.nanu.chat.signalpoc.NanuChatApp)
                ?.container?.notificationTone()?.let {
                    runCatching { builder.setSound(android.net.Uri.parse(it)) }
                }
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify(notifId, builder.build()) }
    }

    /** Drops the stored preview lines for a chat (called when it is opened). */
    @Synchronized
    fun clearHistory(context: Context, peerId: Long) {
        runCatching {
            context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(key(peerId))
                .apply()
        }
    }

    /**
     * Records that this device has seen the conversation up to [messageId].
     * Unlike [clearHistory] this floor is persisted across notifications so a
     * stale duplicate arriving later (FCM fallback, retry, or delayed socket
     * frame) is dropped instead of re-alerting for an already-read message.
     */
    @Synchronized
    fun markSeen(context: Context, peerId: Long, messageId: Long?) {
        if (messageId == null || messageId <= 0L) return
        val current = seenFloor(context, peerId)
        if (messageId <= current) return
        runCatching {
            context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(seenKey(peerId), messageId)
                .apply()
        }
        // Any preview lines at or below the floor are already read; prune them
        // without touching the floor itself.
        val remaining = loadEntries(context, peerId).filter { it.id <= 0L || it.id > messageId }
        if (remaining.size != loadEntries(context, peerId).size) {
            saveEntries(context, peerId, remaining)
        }
    }

    /** Highest server message id already seen in that conversation, or 0. */
    @Synchronized
    fun seenFloor(context: Context, peerId: Long): Long =
        context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
            .getLong(seenKey(peerId), 0L)

    /** True when [messageId] was already read in the conversation on this device. */
    fun isSeen(context: Context, peerId: Long, messageId: Long): Boolean =
        messageId > 0L && messageId <= seenFloor(context, peerId)

    private data class Entry(
        val id: Long,
        val sender: String,
        val text: String,
        /** Wall-clock millis, used by MessagingStyle for the timeline. */
        val at: Long
    )

    private fun key(peerId: Long) = "peer_$peerId"

    private fun seenKey(peerId: Long) = "seen_$peerId"

    private data class RecordResult(
        val entries: List<Entry>,
        val isNew: Boolean,
        val isReplacement: Boolean
    )

    private fun recordEntry(
        context: Context,
        peerId: Long,
        senderName: String,
        body: String,
        messageId: Long?,
        isFallback: Boolean
    ): RecordResult {
        val entries = loadEntries(context, peerId).toMutableList()
        val now = System.currentTimeMillis()
        if (messageId != null) {
            val existingIndex = entries.indexOfFirst { it.id == messageId }
            if (existingIndex >= 0) {
                val existing = entries[existingIndex]
                if (existing.text == body && existing.sender == senderName) {
                    return RecordResult(entries, isNew = false, isReplacement = false)
                }
                // Never downgrade a decrypted preview (or an earlier richer
                // fallback) to a generic placeholder from a slower path.
                if (isFallback) {
                    return RecordResult(entries, isNew = false, isReplacement = false)
                }
                entries[existingIndex] = existing.copy(
                    sender = senderName,
                    text = body,
                    at = now
                )
                saveEntries(context, peerId, entries)
                return RecordResult(entries, isNew = false, isReplacement = true)
            }
        }
        val id = messageId ?: now
        entries.add(Entry(id, senderName, body, now))
        while (entries.size > MAX_HISTORY) entries.removeAt(0)
        saveEntries(context, peerId, entries)
        return RecordResult(entries, isNew = true, isReplacement = false)
    }

    private fun loadEntries(context: Context, peerId: Long): List<Entry> {
        val raw = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
            .getString(key(peerId), null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                Entry(
                    id = item.optLong("id", 0L),
                    sender = item.optString("sender", ""),
                    text = item.optString("text", ""),
                    at = item.optLong("at", 0L)
                ).takeIf { it.text.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveEntries(context: Context, peerId: Long, entries: List<Entry>) {
        if (entries.isEmpty()) {
            clearHistory(context, peerId)
            return
        }
        runCatching {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("sender", entry.sender)
                        .put("text", entry.text)
                        .put("at", entry.at)
                )
            }
            context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(key(peerId), array.toString())
                .apply()
        }
    }
}
