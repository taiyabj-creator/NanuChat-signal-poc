package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Material colour scheme derived from [NanuLightPalette]. Only the chrome roles
 * are set here; the chat-specific tokens (bubbles, wallpaper, ticks) come from
 * [LocalNanuPalette] so both themes stay consistent with WhatsApp.
 */
private val LightScheme = lightColorScheme(
    primary = NanuLightPalette.accent,
    onPrimary = NanuLightPalette.onAccent,
    primaryContainer = NanuLightPalette.outgoingBubble,
    onPrimaryContainer = NanuLightPalette.textPrimary,
    secondary = NanuLightPalette.textSecondary,
    onSecondary = Color.White,
    secondaryContainer = NanuLightPalette.outgoingBubble,
    onSecondaryContainer = NanuLightPalette.teal,
    background = NanuLightPalette.surface,
    onBackground = NanuLightPalette.textPrimary,
    surface = NanuLightPalette.surface,
    onSurface = NanuLightPalette.textPrimary,
    surfaceVariant = NanuLightPalette.field,
    onSurfaceVariant = NanuLightPalette.textSecondary,
    surfaceContainer = NanuLightPalette.field,
    surfaceContainerHigh = NanuLightPalette.field,
    surfaceContainerHighest = NanuLightPalette.field,
    outline = NanuLightPalette.divider,
    outlineVariant = NanuLightPalette.divider,
    error = NanuLightPalette.danger,
    onError = Color.White
)

/** Dark Material scheme: WhatsApp's `#111b21` chrome and `#202c33` fields. */
private val DarkScheme = darkColorScheme(
    primary = NanuDarkPalette.accent,
    onPrimary = NanuDarkPalette.onAccent,
    primaryContainer = NanuDarkPalette.outgoingBubble,
    onPrimaryContainer = NanuDarkPalette.textPrimary,
    secondary = NanuDarkPalette.textSecondary,
    onSecondary = NanuDarkPalette.surface,
    secondaryContainer = NanuDarkPalette.outgoingBubble,
    onSecondaryContainer = NanuDarkPalette.textPrimary,
    background = NanuDarkPalette.surface,
    onBackground = NanuDarkPalette.textPrimary,
    surface = NanuDarkPalette.surface,
    onSurface = NanuDarkPalette.textPrimary,
    surfaceVariant = NanuDarkPalette.field,
    onSurfaceVariant = NanuDarkPalette.textSecondary,
    surfaceContainer = NanuDarkPalette.field,
    surfaceContainerHigh = NanuDarkPalette.field,
    surfaceContainerHighest = NanuDarkPalette.field,
    outline = NanuDarkPalette.divider,
    outlineVariant = NanuDarkPalette.divider,
    error = NanuDarkPalette.danger,
    onError = Color.White
)

private val NanuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * App theme. [darkTheme] is resolved by the caller from the persisted
 * [ThemeMode] (and the system setting when the mode is [ThemeMode.System]), so
 * this composable stays free of storage concerns. [wallpaper] is provided here
 * so the chat canvas can repaint the moment the user picks a new one.
 */
@Composable
fun NanuChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    wallpaper: WallpaperPreset = WallpaperPreset.Default,
    wallpaperImage: WallpaperImage? = null,
    chatTheme: ChatTheme = ChatTheme.Default,
    content: @Composable () -> Unit
) {
    val base = if (darkTheme) NanuDarkPalette else NanuLightPalette
    // The chat theme recolours only the conversation; chrome still follows the
    // app's light/dark mode. A chosen theme also owns the canvas, so a stale
    // solid wallpaper preset does not paint over it (AMOLED and gallery photos
    // still win, matching WhatsApp's per-chat overrides).
    val palette = chatTheme.applyTo(base)
    val effectiveWallpaper = when {
        wallpaperImage != null || wallpaper == WallpaperPreset.Amoled -> wallpaper
        chatTheme != ChatTheme.Default -> WallpaperPreset.Default
        else -> wallpaper
    }
    CompositionLocalProvider(
        LocalNanuPalette provides palette,
        LocalWallpaperPreset provides effectiveWallpaper,
        LocalWallpaperImage provides wallpaperImage,
        LocalChatTheme provides chatTheme
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = NanuTypography,
            shapes = NanuShapes
        ) {
            // A single default text style makes every plain Text() in the app
            // render in Roboto, not just the ones that pick a Material role.
            CompositionLocalProvider(
                LocalTextStyle provides LocalTextStyle.current.copy(
                    fontFamily = NanuFontFamily
                )
            ) {
                content()
            }
        }
    }
}
