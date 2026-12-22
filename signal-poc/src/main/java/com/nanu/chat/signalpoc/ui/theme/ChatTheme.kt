package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * WhatsApp's chat themes.
 *
 * A theme paints the conversation: the canvas behind the messages (with the
 * default doodle texture) and the two bubble fills. Chrome (app bar, composer,
 * sheets) keeps following the light/dark app theme, exactly like WhatsApp, where
 * a chat theme only changes the conversation itself.
 *
 * The default theme is WhatsApp's own palette — cream canvas `#EFEAE2`, outgoing
 * `#D9FDD3`, incoming `#FFFFFF`, and `#0B141A` / `#005C4B` / `#202C33` in dark.
 * The colour families follow WhatsApp's themed bubble approach: a tinted canvas
 * with a matching outgoing bubble whose text stays dark on light and light on
 * dark, so contrast holds in both app themes.
 */
enum class ChatTheme(
    val id: String,
    val label: String,
    val lightBackground: Color,
    val lightOutgoing: Color,
    val lightIncoming: Color,
    val darkBackground: Color,
    val darkOutgoing: Color,
    val darkIncoming: Color
) {
    Default(
        "theme_default", "Default",
        // Light: canvas #ece5dd, outgoing #dcf8c6, incoming #ffffff
        Color(0xFFECE5DD), Color(0xFFDCF8C6), Color(0xFFFFFFFF),
        // Dark: measured WhatsApp dark canvas and bubble fills
        Color(0xFF080C10), Color(0xFF144D37), Color(0xFF20272B)
    ),
    Blue(
        "theme_blue", "Blue",
        Color(0xFFE6F2FB), Color(0xFFD2EAFE), Color(0xFFFFFFFF),
        Color(0xFF0B1A24), Color(0xFF0B4D6B), Color(0xFF1F2C34)
    ),
    Sky(
        "theme_sky", "Sky",
        Color(0xFFDFEEFA), Color(0xFFCBE9FF), Color(0xFFFFFFFF),
        Color(0xFF0A1C26), Color(0xFF0C4A66), Color(0xFF1F2C34)
    ),
    Teal(
        "theme_teal", "Teal",
        Color(0xFFE1F2EF), Color(0xFFCFF6EA), Color(0xFFFFFFFF),
        Color(0xFF081F1D), Color(0xFF0B4A42), Color(0xFF1F2C34)
    ),
    Green(
        "theme_green", "Green",
        Color(0xFFE7F7E3), Color(0xFFD3F8C8), Color(0xFFFFFFFF),
        Color(0xFF0A1F12), Color(0xFF0B5233), Color(0xFF1F2C34)
    ),
    Purple(
        "theme_purple", "Purple",
        Color(0xFFF0E9F9), Color(0xFFEBD9FF), Color(0xFFFFFFFF),
        Color(0xFF16111F), Color(0xFF3B2A5E), Color(0xFF241E2E)
    ),
    Pink(
        "theme_pink", "Pink",
        Color(0xFFFDEBF2), Color(0xFFFFD6E7), Color(0xFFFFFFFF),
        Color(0xFF22101A), Color(0xFF631F42), Color(0xFF2A1B22)
    ),
    Orange(
        "theme_orange", "Orange",
        Color(0xFFFDEFE2), Color(0xFFFFE0C2), Color(0xFFFFFFFF),
        Color(0xFF221408), Color(0xFF6A3A12), Color(0xFF2A201B)
    ),
    Red(
        "theme_red", "Red",
        Color(0xFFFCEBEA), Color(0xFFFFD6D2), Color(0xFFFFFFFF),
        Color(0xFF220E0E), Color(0xFF6A1E1E), Color(0xFF2A1B1B)
    ),
    Yellow(
        "theme_yellow", "Yellow",
        Color(0xFFFEF7DE), Color(0xFFFFF0B3), Color(0xFFFFFFFF),
        Color(0xFF221D08), Color(0xFF5C4B0C), Color(0xFF2A271B)
    ),
    Brown(
        "theme_brown", "Brown",
        Color(0xFFF2EBE4), Color(0xFFEFDCC7), Color(0xFFFFFFFF),
        Color(0xFF1E1712), Color(0xFF4D3A28), Color(0xFF2A241E)
    ),
    Gray(
        "theme_gray", "Gray",
        Color(0xFFEDEFF0), Color(0xFFDDE3E5), Color(0xFFFFFFFF),
        Color(0xFF000000), Color(0xFF2F3A3D), Color(0xFF20282B)
    ),
    Midnight(
        "theme_midnight", "Midnight",
        Color(0xFFEDE7F2), Color(0xFFDED0F0), Color(0xFFFFFFFF),
        Color(0xFF140F1A), Color(0xFF3A2A4A), Color(0xFF221C2A)
    );

    fun background(dark: Boolean): Color = if (dark) darkBackground else lightBackground

    fun outgoing(dark: Boolean): Color = if (dark) darkOutgoing else lightOutgoing

    fun incoming(dark: Boolean): Color = if (dark) darkIncoming else lightIncoming

    /** A palette that keeps the chrome but adopts this theme's conversation. */
    fun applyTo(base: NanuPalette): NanuPalette = base.copy(
        chatBackground = background(base.isDark),
        outgoingBubble = outgoing(base.isDark),
        incomingBubble = incoming(base.isDark)
    )

    /**
     * Saturated accent for the composer's mic/send circle. It follows the chat
     * theme so a Blue chat gets a blue action button, Pink a pink one, etc.,
     * instead of a fixed green.
     */
    fun buttonColor(dark: Boolean = false): Color = when (this) {
        // WhatsApp's dark composer mic is the brighter #21C063 with dark ink;
        // light keeps the classic #25D366 with a white icon.
        Default -> if (dark) Color(0xFF21C063) else Color(0xFF25D366)
        Blue -> Color(0xFF1E88E5)
        Sky -> Color(0xFF039BE5)
        Teal -> Color(0xFF00897B)
        Green -> Color(0xFF25D366)
        Purple -> Color(0xFF8E5BD8)
        Pink -> Color(0xFFE0457B)
        Orange -> Color(0xFFF08A24)
        Red -> Color(0xFFE53935)
        Yellow -> Color(0xFFC9A100)
        Brown -> Color(0xFF8D6E63)
        Gray -> Color(0xFF607D8B)
        Midnight -> Color(0xFF6A4BC7)
    }

    companion object {
        fun fromId(id: String?): ChatTheme =
            entries.firstOrNull { it.id == id } ?: Default
    }
}

/** The chat theme selected in Settings. */
val LocalChatTheme = staticCompositionLocalOf { ChatTheme.Default }
