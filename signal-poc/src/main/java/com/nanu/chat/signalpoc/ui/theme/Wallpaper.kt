package com.nanu.chat.signalpoc.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.io.File

/**
 * Chat wallpapers. WhatsApp offers the default doodle canvas plus a grid of
 * solid/gradient backgrounds, each with its own light and dark variant.
 *
 * [Default] keeps the palette canvas and the doodle texture. Every other preset
 * paints the supplied colour stops (one stop = solid, two = a soft diagonal
 * gradient) and skips the doodle so the colour reads cleanly.
 */
enum class WallpaperPreset(
    val id: String,
    val label: String,
    val lightStops: List<Color>,
    val darkStops: List<Color>
) {
    Default("default", "Default", emptyList(), emptyList()),

    Sage(
        "sage", "Sage",
        listOf(Color(0xFFE7F0E3)),
        listOf(Color(0xFF0E1F1A))
    ),
    Sky(
        "sky", "Sky",
        listOf(Color(0xFFE1EFFA)),
        listOf(Color(0xFF0C1B24))
    ),
    Blush(
        "blush", "Blush",
        listOf(Color(0xFFFCE9EC)),
        listOf(Color(0xFF241014))
    ),
    Sand(
        "sand", "Sand",
        listOf(Color(0xFFF5ECDF)),
        listOf(Color(0xFF201A12))
    ),
    Lavender(
        "lavender", "Lavender",
        listOf(Color(0xFFEFE8F7)),
        listOf(Color(0xFF171327))
    ),
    Graphite(
        "graphite", "Graphite",
        listOf(Color(0xFFECEDEF)),
        listOf(Color(0xFF0F1114))
    ),
    Midnight(
        "midnight", "Midnight",
        listOf(Color(0xFFDDE3EA)),
        listOf(Color(0xFF060D12))
    ),
    Sunset(
        "sunset", "Sunset",
        listOf(Color(0xFFFFE2C6), Color(0xFFFFC9DE)),
        listOf(Color(0xFF2A1520), Color(0xFF101B2A))
    ),
    Ocean(
        "ocean", "Ocean",
        listOf(Color(0xFFD8F5EE), Color(0xFFCFE5FF)),
        listOf(Color(0xFF06201E), Color(0xFF0A1A2A))
    ),

    /**
     * Pure black in both themes. AMOLED panels switch those pixels off, so the
     * chat chrome is the only lit surface.
     */
    Amoled(
        "amoled", "AMOLED",
        listOf(Color.Black),
        listOf(Color.Black)
    );

    /** Colour stops for the active theme. Empty for [Default]. */
    fun stops(dark: Boolean): List<Color> = if (dark) darkStops else lightStops

    /**
     * Brush for a non-default wallpaper, or null when [Default] should draw the
     * palette canvas + doodle instead.
     */
    fun brush(dark: Boolean): Brush? {
        val stops = stops(dark)
        return when (stops.size) {
            0 -> null
            1 -> Brush.linearGradient(listOf(stops[0], stops[0]))
            else -> Brush.linearGradient(stops)
        }
    }
}

/** The wallpaper selected in Settings. Provided next to [LocalNanuPalette]. */
val LocalWallpaperPreset = staticCompositionLocalOf { WallpaperPreset.Default }

/**
 * A wallpaper chosen from the device gallery.
 *
 * [amoled] applies the "AMOLED black" grade: deep shadows are pushed to true
 * black so only the coloured parts of the photo light up the panel.
 */
data class WallpaperImage(
    val file: File,
    val amoled: Boolean
)

/** Custom photo wallpaper, or null when a preset is active. */
val LocalWallpaperImage = staticCompositionLocalOf<WallpaperImage?> { null }

/** Resolve a stored id, falling back to [WallpaperPreset.Default]. */
fun wallpaperById(id: String?): WallpaperPreset =
    WallpaperPreset.entries.firstOrNull { it.id == id } ?: WallpaperPreset.Default
