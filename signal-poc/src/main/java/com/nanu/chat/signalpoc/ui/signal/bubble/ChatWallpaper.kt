package com.nanu.chat.signalpoc.ui.signal.bubble

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nanu.chat.signalpoc.ui.theme.LocalNanuPalette
import com.nanu.chat.signalpoc.ui.theme.LocalWallpaperImage
import com.nanu.chat.signalpoc.ui.theme.LocalWallpaperPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * WhatsApp's chat wallpaper is a tiled doodle of small line glyphs over a cream
 * base.
 *
 * This draws an *equivalent* pattern with our own glyph shapes instead of
 * shipping WhatsApp's artwork: same visual effect (a faint repeating doodle that
 * keeps the cream canvas from looking flat) without copying a proprietary
 * asset. The glyphs are stroked outlines at ~5% opacity, so the pattern reads as
 * texture and never competes with message copy.
 */
@Composable
fun ChatWallpaper(modifier: Modifier = Modifier) {
    val palette = LocalNanuPalette.current
    val preset = LocalWallpaperPreset.current
    val custom = LocalWallpaperImage.current

    // A gallery photo always wins over the colour presets.
    if (custom != null) {
        val image by produceState<ImageBitmap?>(null, custom.file.absolutePath) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    android.graphics.BitmapFactory.decodeFile(custom.file.absolutePath)
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
        val photo = image
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = if (custom.amoled) AmoledWallpaperFilter else null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    val brush = preset.brush(palette.isDark)

    if (brush == null) {
        // Default: palette canvas plus the faint doodle texture. The ink is
        // captured here, in composition, because the Canvas lambda is a draw
        // scope and cannot read composition locals.
        val ink = palette.doodleInk.copy(alpha = if (palette.isDark) 0.055f else 0.05f)
        Canvas(
            modifier = modifier
                .fillMaxSize()
                .background(palette.chatBackground)
        ) {
            val tile = 120.dp.toPx()
            val stroke = Stroke(width = 1.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)

            var y = 0f
            var row = 0
            while (y < size.height + tile) {
                // Offset alternate rows so the pattern does not form visible columns.
                var x = if (row % 2 == 0) 0f else tile / 2f
                while (x < size.width + tile) {
                    drawGlyphRow(ink, stroke, x, y, tile)
                    x += tile
                }
                y += tile
                row++
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(brush)
        )
    }
}

/**
 * "AMOLED black" grade: colours are pushed apart and shadows are crushed to
 * true black, so only the coloured parts of a photo light up the panel.
 *
 * The matrix is saturation (1.35x) followed by contrast (1.55x) with a -42
 * black lift, composed by hand because [ColorMatrix] has no post-concat.
 */
val AmoledWallpaperFilter: ColorFilter = ColorFilter.colorMatrix(
    amoledGradeMatrix(saturation = 1.35f, contrast = 1.55f, blackPoint = 42f)
)

private fun amoledGradeMatrix(
    saturation: Float,
    contrast: Float,
    blackPoint: Float
): ColorMatrix {
    // Rec. 709 luminance weights, the same ones setToSaturation uses.
    val lr = 0.213f
    val lg = 0.715f
    val lb = 0.072f
    val inv = 1f - saturation

    val sat = floatArrayOf(
        lr * inv + saturation, lg * inv, lb * inv, 0f, 0f,
        lr * inv, lg * inv + saturation, lb * inv, 0f, 0f,
        lr * inv, lg * inv, lb * inv + saturation, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    // Scale each row by the contrast and shift it towards black.
    for (row in 0 until 3) {
        for (col in 0 until 5) {
            sat[row * 5 + col] = when (col) {
                4 -> sat[row * 5 + col] * contrast - blackPoint
                else -> sat[row * 5 + col] * contrast
            }
        }
    }
    return ColorMatrix(sat)
}

/** Four small glyphs inside one tile cell. */
private fun DrawScope.drawGlyphRow(
    ink: Color,
    stroke: Stroke,
    x: Float,
    y: Float,
    tile: Float
) {
    val unit = tile / 12f

    // Speech bubble outline.
    drawRoundRect(
        color = ink,
        topLeft = Offset(x + unit, y + unit),
        size = Size(unit * 4f, unit * 3f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(unit),
        style = stroke
    )

    // Star.
    drawPath(starPath(x + unit * 7.5f, y + unit * 2.5f, unit * 1.8f), ink, style = stroke)

    // Heart.
    drawPath(heartPath(x + unit * 2.5f, y + unit * 7.5f, unit * 2f), ink, style = stroke)

    // Clock face with a hand.
    val clockCenter = Offset(x + unit * 8.5f, y + unit * 8f)
    drawCircle(color = ink, radius = unit * 2f, center = clockCenter, style = stroke)
    drawLine(
        color = ink,
        start = clockCenter,
        end = Offset(clockCenter.x, clockCenter.y - unit * 1.2f),
        strokeWidth = stroke.width,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
    drawLine(
        color = ink,
        start = clockCenter,
        end = Offset(clockCenter.x + unit * 0.9f, clockCenter.y),
        strokeWidth = stroke.width,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

private fun starPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    val points = 5
    for (i in 0 until points * 2) {
        val radius = if (i % 2 == 0) r else r * 0.45f
        val angle = (-Math.PI / 2) + i * Math.PI / points
        val px = cx + (radius * Math.cos(angle)).toFloat()
        val py = cy + (radius * Math.sin(angle)).toFloat()
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

private fun heartPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx, cy + r * 0.85f)
    cubicTo(
        cx - r * 1.6f, cy - r * 0.35f,
        cx - r * 0.45f, cy - r * 1.5f,
        cx, cy - r * 0.5f
    )
    cubicTo(
        cx + r * 0.45f, cy - r * 1.5f,
        cx + r * 1.6f, cy - r * 0.35f,
        cx, cy + r * 0.85f
    )
    close()
}
