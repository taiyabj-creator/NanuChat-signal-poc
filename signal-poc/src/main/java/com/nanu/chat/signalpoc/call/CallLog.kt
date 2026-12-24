package com.nanu.chat.signalpoc.call

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** One persisted entry in the local call history / chat call bubbles. */
data class CallLogEntry(
    val id: Long,
    val peerId: Long,
    val peerName: String,
    val video: Boolean,
    val outgoing: Boolean,
    val missed: Boolean,
    val answeredElsewhere: Boolean,
    val answered: Boolean,
    val durationSec: Long,
    val timestamp: Long,
    val reason: String = ""
) {
    /** Bold first line in the chat bubble and Calls tab. */
    fun title(): String = when {
        missed && !outgoing -> if (video) "Missed video call" else "Missed voice call"
        video -> "Video call"
        else -> "Voice call"
    }

    /** Second line inside the chat call bubble. */
    fun bubbleSubtitle(): String = when {
        answeredElsewhere -> "Answered on other device"
        missed -> "Tap to call back"
        answered -> formatCallDuration(durationSec)
        else -> when (reason) {
            "declined" -> "Declined"
            "no_answer" -> "No answer"
            "cancelled" -> "Cancelled"
            "busy" -> "Line busy"
            "unavailable" -> "Unavailable"
            "permission_denied" -> "Permission denied"
            "failed", "no_connection", "connection_lost" -> "Call failed"
            else -> "Tap to call back"
        }
    }
}

fun formatCallDuration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    return when {
        s < 60 -> if (s == 1L) "1 second" else "$s seconds"
        s < 3600 -> {
            val m = s / 60
            if (m == 1L) "1 minute" else "$m minutes"
        }
        else -> {
            val h = s / 3600
            val m = (s % 3600) / 60
            when {
                m == 0L -> if (h == 1L) "1 hour" else "$h hours"
                else -> "$h h $m min"
            }
        }
    }
}

/**
 * Local call history backed by SharedPreferences. Kept separate from the
 * encrypted message database so it cannot affect message sync or migrations.
 */
class CallLogStore(context: Context, userId: Long) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "nanuchat_call_log_$userId",
        Context.MODE_PRIVATE
    )

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<CallLogEntry>> = _entries.asStateFlow()

    @Synchronized
    fun add(entry: CallLogEntry) {
        val current = _entries.value
        val next = (listOf(entry) + current)
            .distinctBy { it.id }
            .sortedByDescending { it.timestamp }
            .take(MAX_ENTRIES)
        _entries.value = next
        save(next)
    }

    /** Removes history for one peer (used when clearing a chat locally). */
    @Synchronized
    fun removePeer(peerId: Long) {
        val next = _entries.value.filterNot { it.peerId == peerId }
        _entries.value = next
        save(next)
    }

    fun newId(): Long = System.currentTimeMillis() * 1000L + Random.nextInt(1000)

    private fun load(): List<CallLogEntry> = runCatching {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optLong("id", 0L)
            val peerId = o.optLong("peer_id", 0L)
            val timestamp = o.optLong("timestamp", 0L)
            if (id == 0L || peerId == 0L || timestamp == 0L) return@mapNotNull null
            CallLogEntry(
                id = id,
                peerId = peerId,
                peerName = o.optString("peer_name", "User $peerId"),
                video = o.optBoolean("video", false),
                outgoing = o.optBoolean("outgoing", false),
                missed = o.optBoolean("missed", false),
                answeredElsewhere = o.optBoolean("answered_elsewhere", false),
                answered = o.optBoolean("answered", false),
                durationSec = o.optLong("duration_sec", 0L),
                timestamp = timestamp,
                reason = o.optString("reason", "")
            )
        }.sortedByDescending { it.timestamp }
    }.getOrDefault(emptyList())

    private fun save(entries: List<CallLogEntry>) {
        runCatching {
            val array = JSONArray()
            entries.forEach { e ->
                array.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("peer_id", e.peerId)
                        .put("peer_name", e.peerName)
                        .put("video", e.video)
                        .put("outgoing", e.outgoing)
                        .put("missed", e.missed)
                        .put("answered_elsewhere", e.answeredElsewhere)
                        .put("answered", e.answered)
                        .put("duration_sec", e.durationSec)
                        .put("timestamp", e.timestamp)
                        .put("reason", e.reason)
                )
            }
            prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
        }
    }

    private companion object {
        const val KEY_ENTRIES = "entries"
        const val MAX_ENTRIES = 500
    }
}
