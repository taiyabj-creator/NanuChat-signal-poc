package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The full NanuChat palette, split out of [Color.kt] so a single theme switch
 * can swap every token at once.
 *
 * WhatsApp ships two complete palettes (light and dark). Every value below was
 * read from the WhatsApp Android 2.26.47.72 resource table; the dark column is
 * the same token set used by WhatsApp's "Dark" theme, not an algorithmic
 * inversion, which is why the greens and blues stay recognisable.
 *
 * The screen code keeps using the historical token names (`Mist`, `Mint`,
 * `SignalCanvas`, `Wa*`). Each of those is now a `@Composable` getter over
 * [LocalNanuPalette], so switching [NanuChatTheme]'s `darkTheme` argument
 * recolours the whole app without touching the ~200 call sites.
 */
@Immutable
data class NanuPalette(
    val isDark: Boolean,
    /** App bar, sheets, cards, list background. */
    val surface: Color,
    /** Base colour behind the messages (the wallpaper canvas). */
    val chatBackground: Color,
    /** Outgoing bubble fill. */
    val outgoingBubble: Color,
    /** Incoming bubble fill. */
    val incomingBubble: Color,
    /** Primary copy and icons. */
    val textPrimary: Color,
    /** Timestamps, status line, placeholder text. */
    val textSecondary: Color,
    /** Send button, FAB, active states. */
    val accent: Color,
    /** Brand green used by the logo and the original header. */
    val brandGreen: Color,
    /** Legacy teal used by the wordmark. */
    val teal: Color,
    /** Input field and pressed-row fill. */
    val field: Color,
    /** Hairline dividers. */
    val divider: Color,
    /** Read-receipt double tick. */
    val tickRead: Color,
    /** Timestamp / status ink inside an outgoing bubble. */
    val outgoingMeta: Color,
    /** Timestamp / status ink inside an incoming bubble. */
    val incomingMeta: Color,
    /** Date-chip and unread-divider fill. */
    val pillBackground: Color,
    /** Date-chip label ink. */
    val pillText: Color,
    /** Unread-divider label ink. */
    val pillTextStrong: Color,
    /** Destructive red. */
    val danger: Color,
    /** Tappable links. */
    val link: Color,
    /** Doodle glyph ink drawn over [chatBackground] by the default wallpaper. */
    val doodleInk: Color,
    /** Content colour used on top of [accent] (white in both themes). */
    val onAccent: Color = Color.White
)

/** WhatsApp light theme (white chrome, canvas #ece5dd, outgoing #dcf8c6, accent #128c7e). */
val NanuLightPalette = NanuPalette(
    isDark = false,
    surface = Color(0xFFFFFFFF),
    chatBackground = Color(0xFFECE5DD),
    outgoingBubble = Color(0xFFDCF8C6),
    incomingBubble = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF111B21),
    textSecondary = Color(0xFF667781),
    accent = Color(0xFF128C7E),
    brandGreen = Color(0xFF25D366),
    teal = Color(0xFF128C7E),
    field = Color(0xFFF0F2F5),
    divider = Color(0xFFE9EDEF),
    tickRead = Color(0xFF53BDEB),
    outgoingMeta = Color(0xFF667781),
    incomingMeta = Color(0xFF667781),
    pillBackground = Color(0xFFFFFFFF),
    pillText = Color(0xFF667781),
    pillTextStrong = Color(0xFF111B21),
    danger = Color(0xFFEA0038),
    link = Color(0xFF027EB5),
    doodleInk = Color(0xFF111B21)
)

/**
 * WhatsApp dark theme (measured from the shipping Android client): near-black
 * blue canvas `#080C10`, chrome `#0A1014`, incoming bubble `#20272B`,
 * outgoing bubble `#144D37`, pill `#12181C`, link / mic `#21C063`.
 */
val NanuDarkPalette = NanuPalette(
    isDark = true,
    surface = Color(0xFF0A1014),
    chatBackground = Color(0xFF080C10),
    outgoingBubble = Color(0xFF144D37),
    incomingBubble = Color(0xFF20272B),
    textPrimary = Color(0xFFF7F8FA),
    textSecondary = Color(0xFF8D9599),
    accent = Color(0xFF21C063),
    brandGreen = Color(0xFF25D366),
    teal = Color(0xFF128C7E),
    field = Color(0xFF20272B),
    divider = Color(0xFF1F2A30),
    tickRead = Color(0xFF53BDEB),
    outgoingMeta = Color(0xFFA1B8AF),
    incomingMeta = Color(0xFFA6A9AA),
    pillBackground = Color(0xFF12181C),
    pillText = Color(0xFF8D9599),
    pillTextStrong = Color(0xFFF7F8FA),
    danger = Color(0xFFF15C6D),
    link = Color(0xFF21C063),
    doodleInk = Color(0xFFF7F8FA)
)

/** The palette for the current theme. Read by the token getters in Color.kt. */
val LocalNanuPalette = staticCompositionLocalOf { NanuLightPalette }

/**
 * How the user wants the app painted. Persisted as its [id] in SharedPreferences
 * so a process restart keeps the choice.
 */
enum class ThemeMode(val id: String, val label: String) {
    System("system", "System"),
    Light("light", "Light"),
    Dark("dark", "Dark");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: System
    }
}
