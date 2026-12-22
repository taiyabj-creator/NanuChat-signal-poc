package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * NanuChat colour tokens.
 *
 * Every token is a `@Composable` getter over [LocalNanuPalette], so the value
 * follows the active light/dark theme. The names are historical (the chat screen
 * was first ported from Signal's dark theme, then flipped to WhatsApp light);
 * they map 1:1 onto [NanuPalette] fields so the ~200 existing call sites did not
 * have to be renamed.
 *
 * Because the getters are composable, they may only be read from composable
 * code. Values that must be captured for a draw lambda should be read into a
 * local first (see [com.nanu.chat.signalpoc.ui.signal.bubble.ChatWallpaper]).
 */

// ---------------------------------------------------------------------------
// WhatsApp tokens
// ---------------------------------------------------------------------------

/** App bar, sheets, cards. */
val WaSurface: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.surface

/** Base colour of the chat wallpaper. */
val WaChatBackground: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.chatBackground

/** Outgoing bubble. */
val WaOutgoingBubble: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingBubble

/** Incoming bubble. */
val WaIncomingBubble: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.incomingBubble

/** Primary copy and icons. */
val WaTextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textPrimary

/** Timestamps, status line, placeholder text. */
val WaTextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textSecondary

/** Accent used for the send button, FAB and active states. */
val WaAccent: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.accent

/** Brand green. */
val WaBrandGreen: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.brandGreen

/** Legacy teal header / wordmark. */
val WaTeal: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.teal

/** Input field / pressed row fill. */
val WaField: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.field

/** Hairline dividers. */
val WaDivider: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.divider

/** Read receipt double tick. */
val WaTickRead: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.tickRead

/** Destructive red. */
val WaDanger: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.danger

/** Tappable text links. */
val WaLink: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.link

/** Timestamp / tick ink inside an outgoing bubble. */
val WaOutgoingMeta: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingMeta

/** Timestamp ink inside an incoming bubble. */
val WaIncomingMeta: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.incomingMeta

/** Date-chip / unread-divider fill. */
val WaPillBackground: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.pillBackground

/** Date-chip label ink. */
val WaPillText: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.pillText

/** Unread-divider label ink. */
val WaPillTextStrong: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.pillTextStrong

// ---------------------------------------------------------------------------
// Aliases kept for existing call sites
// ---------------------------------------------------------------------------

val Ink: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.surface
val InkSurface: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.surface
val InkElevated: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.field
val InkOutline: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.divider

/** Primary text/icon colour. */
val Mist: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textPrimary

/** Secondary text/icon colour. */
val MistMuted: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textSecondary

/** Accent. */
val Mint: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.accent
val MintInk: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.onAccent
val MintContainer: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingBubble
val MintOnContainer: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textPrimary

val Coral: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.danger

/** Read-receipt ticks: WhatsApp blue double check. */
val TickRead: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.tickRead

/** Bubble tints. */
val BubbleOutgoing: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingBubble
val BubbleIncoming: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.incomingBubble

/**
 * Chat-screen semantics. These names are historical: the conversation screen
 * was first ported from Signal's dark theme. The values now come from the active
 * NanuChat palette.
 */
val SignalCanvas: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.chatBackground
val SignalSurface: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.surface
val SignalField: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.field
val SignalOutgoingBubble: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingBubble
val SignalOutgoingText: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textPrimary
val SignalOutgoingMeta: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.outgoingMeta
val SignalIncomingMeta: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.incomingMeta
val SignalIncomingBubble: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.incomingBubble
val SignalIncomingText: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textPrimary
val SignalSecondaryText: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.textSecondary
val SignalDivider: Color
    @Composable @ReadOnlyComposable get() = LocalNanuPalette.current.divider
