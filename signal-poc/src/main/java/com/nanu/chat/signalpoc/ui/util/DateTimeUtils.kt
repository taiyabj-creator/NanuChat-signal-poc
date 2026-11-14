package com.nanu.chat.signalpoc.ui.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Server timestamps are epoch seconds; locally inserted rows use epoch seconds
 * too, but older rows may already hold milliseconds. Everything is normalised
 * here so the UI never has to think about it.
 */
fun toEpochMillis(timestamp: Long): Long =
    if (timestamp < 10_000_000_000L) timestamp * 1000L else timestamp

fun formatClock(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(toEpochMillis(timestamp)))

/** Compact stamp for the conversation list. */
fun formatConversationTime(timestamp: Long): String {
    val millis = toEpochMillis(timestamp)
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }

    return when {
        isSameDay(now, then) -> formatClock(timestamp)
        isYesterday(now, then) -> "Yesterday"
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            SimpleDateFormat("EEE", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(millis))
    }
}

/** Day header shown between messages. */
fun formatDayHeader(timestamp: Long): String {
    val millis = toEpochMillis(timestamp)
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }

    return when {
        isSameDay(now, then) -> "Today"
        isYesterday(now, then) -> "Yesterday"
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

/** Full date + time, used by the Message Info sheet. */
fun formatFullStamp(timestamp: Long): String =
    SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.getDefault())
        .format(Date(toEpochMillis(timestamp)))

/** "Last seen" format for presence: "Last seen HH:mm" or "Last seen DD/MM/YY". */
fun formatLastSeen(timestamp: Long): String {
    val millis = toEpochMillis(timestamp)
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }

    return when {
        isSameDay(now, then) -> "Last seen ${formatClock(timestamp)}"
        isYesterday(now, then) -> "Last seen Yesterday ${formatClock(timestamp)}"
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            "Last seen ${SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(millis))}"
        else -> "Last seen ${SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault()).format(Date(millis))}"
    }
}

/** Stable key for grouping messages under one day header. */
fun dayKey(timestamp: Long): Int {
    val calendar = Calendar.getInstance().apply { timeInMillis = toEpochMillis(timestamp) }
    return calendar.get(Calendar.YEAR) * 1000 +
        calendar.get(Calendar.DAY_OF_YEAR)
}

private fun isSameDay(a: Calendar, b: Calendar): Boolean =
    a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

private fun isYesterday(now: Calendar, then: Calendar): Boolean {
    val yesterday = now.clone() as Calendar
    yesterday.add(Calendar.DAY_OF_YEAR, -1)
    return isSameDay(yesterday, then)
}
