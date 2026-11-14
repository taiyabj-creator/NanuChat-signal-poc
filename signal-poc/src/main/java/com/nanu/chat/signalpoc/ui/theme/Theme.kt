package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NanuColors = darkColorScheme(
    primary = Mint,
    onPrimary = MintInk,
    primaryContainer = MintContainer,
    onPrimaryContainer = MintOnContainer,
    secondary = MistMuted,
    onSecondary = Ink,
    background = Ink,
    onBackground = Mist,
    surface = InkSurface,
    onSurface = Mist,
    surfaceVariant = InkElevated,
    onSurfaceVariant = MistMuted,
    surfaceContainer = InkElevated,
    outline = InkOutline,
    outlineVariant = InkOutline,
    error = Coral,
    onError = Color.White
)

private val NanuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NanuChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NanuColors,
        typography = NanuTypography,
        shapes = NanuShapes,
        content = content
    )
}
