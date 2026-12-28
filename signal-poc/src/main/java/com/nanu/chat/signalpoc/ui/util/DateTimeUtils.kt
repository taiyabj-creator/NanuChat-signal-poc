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

/**
 * WhatsApp bubble / list clock: 12-hour with lower-case am/pm and the narrow
 * no-break space WhatsApp inserts before the meridiem ("9:24\u202Fpm").
 */
fun formatClock(timestamp: Long): String {
    val raw = SimpleDateFormat("h:mm a", Locale.getDefault())
        .format(Date(toEpochMillis(timestamp)))
    return raw
        .replace(" AM", "\u202Fam")
        .replace(" PM", "\u202Fpm")
        .replace(" am", "\u202Fam")
        .replace(" pm", "\u202Fpm")
}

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

/**
 * Receipt glyph for the chat list's last outgoing message.
 *
 * Mirrors the bubble ticks: pending is an open circle, sent is one tick, and a
 * confirmed receipt from the peer's device is the double tick. Read state is
 * only a colour change (the [WaTickRead] tint is applied by the caller), so the
 * glyph itself stays identical whether or not the peer has opened it.
 */
fun listTickLabel(status: String, readAt: Long?, deliveredAt: Long?): String = when (status) {
    "failed" -> "⚠"
    "pending" -> "◌"
    "delivered" -> "✓✓"
    "sent" -> if (readAt != null || deliveredAt != null) "✓✓" else "✓"
    else -> "✓"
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

/**
 * Full "last seen" copy used in the profile sheet and as the transient first
 * line in the chat header, matching WhatsApp's wording:
 * "last seen today at 9:15 pm", "last seen yesterday at 9:15 pm",
 * "last seen Mon at 9:15 pm", or "last seen 28/12/25".
 */
fun formatLastSeen(timestamp: Long): String {
    val millis = toEpochMillis(timestamp)
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }

    return when {
        isSameDay(now, then) -> "last seen today at ${formatClock(timestamp)}"
        isYesterday(now, then) -> "last seen yesterday at ${formatClock(timestamp)}"
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            "last seen ${SimpleDateFormat("EEE", Locale.getDefault()).format(Date(millis))} at ${formatClock(timestamp)}"
        else -> "last seen ${SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(millis))}"
    }
}

/**
 * Short "last seen" that the chat header collapses to after the full line
 * slides towards the avatar, like WhatsApp: just the clock for today,
 * "Yesterday" / weekday for recent days, or the date for older ones.
 */
fun formatLastSeenShort(timestamp: Long): String {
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
