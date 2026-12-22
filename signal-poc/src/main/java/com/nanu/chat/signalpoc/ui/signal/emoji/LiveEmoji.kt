package com.nanu.chat.signalpoc.ui.signal.emoji

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * WhatsApp animates a small, fixed set of emoji when they are sent alone in a
 * message (and when they are used as a reaction). This mirrors that behaviour.
 *
 * The animations are hand-built with Compose transforms rather than WhatsApp's
 * private Lottie files, so the timing and feel follow WhatsApp (one playful
 * cycle, tap to replay or stop) while the artwork stays the system emoji font.
 */
enum class LiveEmojiEffect(val durationMs: Int) {
    HeartBeat(1100),
    Laugh(900),
    Fire(1200),
    Cry(1150),
    Sparkle(1200),
    Pulse(900),
    Bounce(820),
    Kiss(900),
    Nod(820),
    Skull(950),
    Thumb(820),
    Pray(1000),
    Love(1000),
    Grin(820),
    Sad(1000),
    Plead(1100)
}

/** Normalised emoji (variation selectors removed) to its animation. */
val LiveEmojiEffects: Map<String, LiveEmojiEffect> = mapOf(
    "\u2764" to LiveEmojiEffect.HeartBeat,          // ❤️
    "\uD83E\uDD70" to LiveEmojiEffect.Love,         // 🥰
    "\uD83D\uDE0D" to LiveEmojiEffect.Love,         // 😍
    "\uD83D\uDC98" to LiveEmojiEffect.HeartBeat,    // 💘
    "\uD83D\uDC96" to LiveEmojiEffect.HeartBeat,    // 💖
    "\uD83D\uDC97" to LiveEmojiEffect.HeartBeat,    // 💗
    "\uD83D\uDC95" to LiveEmojiEffect.HeartBeat,    // 💕
    "\uD83D\uDC9E" to LiveEmojiEffect.HeartBeat,    // 💞
    "\uD83D\uDC94" to LiveEmojiEffect.HeartBeat,    // 💔
    "\uD83E\uDE77" to LiveEmojiEffect.HeartBeat,    // 🩷
    "\uD83D\uDC9B" to LiveEmojiEffect.HeartBeat,    // 💛
    "\uD83D\uDC9A" to LiveEmojiEffect.HeartBeat,    // 💚
    "\uD83E\uDE75" to LiveEmojiEffect.HeartBeat,    // 🩵
    "\uD83D\uDC9C" to LiveEmojiEffect.HeartBeat,    // 💜
    "\uD83D\uDDA4" to LiveEmojiEffect.HeartBeat,    // 🖤
    "\uD83E\uDE76" to LiveEmojiEffect.HeartBeat,    // 🩶
    "\uD83E\uDD0D" to LiveEmojiEffect.HeartBeat,    // 🤍
    "\uD83E\uDD0E" to LiveEmojiEffect.HeartBeat,    // 🤎
    "\uD83D\uDE02" to LiveEmojiEffect.Laugh,        // 😂
    "\uD83D\uDE06" to LiveEmojiEffect.Grin,         // 😁
    "\uD83D\uDE05" to LiveEmojiEffect.Laugh,        // 😅
    "\uD83D\uDE0E" to LiveEmojiEffect.Nod,          // 😎
    "\uD83D\uDE09" to LiveEmojiEffect.Nod,          // 😉
    "\uD83D\uDE18" to LiveEmojiEffect.Kiss,         // 😘
    "\uD83E\uDD73" to LiveEmojiEffect.Bounce,       // 🥳
    "\uD83D\uDE14" to LiveEmojiEffect.Sad,          // 😔
    "\uD83E\uDD7A" to LiveEmojiEffect.Plead,        // 🥺
    "\uD83D\uDC80" to LiveEmojiEffect.Skull,        // 💀
    "\uD83D\uDE2D" to LiveEmojiEffect.Cry,          // 😭
    "\uD83D\uDE2C" to LiveEmojiEffect.Laugh,        // 😬
    "\u2728" to LiveEmojiEffect.Sparkle,            // ✨
    "\uD83D\uDCAF" to LiveEmojiEffect.Pulse,        // 💯
    "\uD83D\uDD25" to LiveEmojiEffect.Fire,         // 🔥
    "\uD83D\uDC4D" to LiveEmojiEffect.Thumb,        // 👍
    "\uD83D\uDE4F" to LiveEmojiEffect.Pray          // 🙏
)

/** The transform applied at progress [0..1] of an animation. */
private data class EmojiTransform(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotation: Float = 0f,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val alpha: Float = 1f
)

private fun transformFor(effect: LiveEmojiEffect, t: Float): EmojiTransform {
    val wave = sin(t * PI.toFloat()).coerceAtLeast(0f)
    val decay = 1f - t
    return when (effect) {
        LiveEmojiEffect.HeartBeat -> {
            // Two quick beats, then settle, like a real pulse.
            val beat = sin(t * PI.toFloat() * 4f).coerceAtLeast(0f)
            EmojiTransform(
                scaleX = 1f + 0.30f * beat,
                scaleY = 1f + 0.30f * beat,
                rotation = 4f * sin(t * PI.toFloat() * 4f) * decay
            )
        }
        LiveEmojiEffect.Laugh -> EmojiTransform(
            rotation = 12f * sin(t * PI.toFloat() * 6f) * decay,
            scaleX = 1f + 0.10f * wave,
            scaleY = 1f + 0.10f * wave,
            translationY = -5f * wave
        )
        LiveEmojiEffect.Fire -> EmojiTransform(
            scaleX = 1f - 0.08f * sin(t * PI.toFloat() * 9f),
            scaleY = 1f + 0.18f * sin(t * PI.toFloat() * 9f),
            rotation = 4f * sin(t * PI.toFloat() * 6f) * decay,
            alpha = 0.9f + 0.1f * wave
        )
        LiveEmojiEffect.Cry -> EmojiTransform(
            translationX = 3f * sin(t * PI.toFloat() * 18f) * decay,
            translationY = 5f * wave,
            scaleX = 0.95f,
            scaleY = 0.95f
        )
        LiveEmojiEffect.Sparkle -> EmojiTransform(
            rotation = 540f * t,
            scaleX = 0.75f + 0.45f * wave,
            scaleY = 0.75f + 0.45f * wave,
            alpha = 0.7f + 0.3f * wave
        )
        LiveEmojiEffect.Pulse -> EmojiTransform(
            scaleX = 1f + 0.22f * wave,
            scaleY = 1f + 0.22f * wave
        )
        LiveEmojiEffect.Bounce -> EmojiTransform(
            translationY = -15f * wave,
            scaleX = 1f + 0.10f * wave,
            scaleY = 1f - 0.08f * wave
        )
        LiveEmojiEffect.Kiss -> EmojiTransform(
            scaleX = 1f + 0.22f * wave,
            scaleY = 1f + 0.22f * wave,
            rotation = -10f * sin(t * PI.toFloat() * 2f) * decay
        )
        LiveEmojiEffect.Nod -> EmojiTransform(
            rotation = 14f * sin(t * PI.toFloat() * 4f) * decay,
            translationY = 3f * sin(t * PI.toFloat() * 4f) * decay
        )
        LiveEmojiEffect.Skull -> EmojiTransform(
            rotation = 15f * sin(t * PI.toFloat() * 6f) * decay,
            scaleX = 1f + 0.10f * wave,
            scaleY = 1f + 0.10f * wave
        )
        LiveEmojiEffect.Thumb -> EmojiTransform(
            translationY = -12f * wave,
            rotation = -14f * wave
        )
        LiveEmojiEffect.Pray -> EmojiTransform(
            scaleX = 1f + 0.14f * wave,
            scaleY = 1f + 0.14f * wave,
            alpha = 0.85f + 0.15f * wave
        )
        LiveEmojiEffect.Love -> EmojiTransform(
            scaleX = 1f + 0.25f * sin(t * PI.toFloat() * 3f).coerceAtLeast(0f),
            scaleY = 1f + 0.25f * sin(t * PI.toFloat() * 3f).coerceAtLeast(0f),
            rotation = 7f * sin(t * PI.toFloat() * 2f) * decay
        )
        LiveEmojiEffect.Grin -> EmojiTransform(
            scaleX = 1f + 0.14f * wave,
            scaleY = 1f + 0.14f * wave,
            translationY = -8f * wave
        )
        LiveEmojiEffect.Sad -> EmojiTransform(
            translationY = 8f * wave,
            scaleX = 0.93f,
            scaleY = 0.93f,
            alpha = 0.85f
        )
        LiveEmojiEffect.Plead -> EmojiTransform(
            translationX = 2.5f * sin(t * PI.toFloat() * 14f) * decay,
            scaleX = 0.9f + 0.12f * wave,
            scaleY = 0.9f + 0.12f * wave
        )
    }
}

/** Removes the emoji variation selector so "❤️" and "❤" share one entry. */
fun normalizeEmoji(text: String): String = text.replace("\uFE0F", "")

object EmojiText {

    fun countGraphemes(text: String): Int {
        if (text.isEmpty()) return 0
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        var count = 0
        var index = iterator.first()
        while (index != BreakIterator.DONE) {
            count++
            index = iterator.next()
        }
        // BreakIterator reports a trailing empty boundary in some locales.
        return if (count > 1 && text.endsWith("\u200D")) count - 1 else count
    }

    private fun isSkinTone(cp: Int) = cp in 0x1F3FB..0x1F3FF

    private fun isEmojiCodePoint(cp: Int): Boolean {
        if (cp == 0xFE0F || cp == 0x200D || cp == 0x20E3) return true
        if (isSkinTone(cp)) return true
        if (cp in 0x1F000..0x1FAFF) return true
        if (cp in 0x2600..0x27BF) return true
        if (cp in 0x2B00..0x2BFF) return true
        if (cp in 0xE0020..0xE007F) return true
        return cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 ||
            cp == 0x2122 || cp == 0x2139 || cp == 0x3030 || cp == 0x303D ||
            cp == 0x3297 || cp == 0x3299
    }

    /** True when [text] is one to three emoji and nothing else. */
    fun isEmojiOnly(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 96) return false
        if (countGraphemes(trimmed) !in 1..3) return false

        var sawEmoji = false
        var index = 0
        while (index < trimmed.length) {
            val cp = trimmed.codePointAt(index)
            if (!isEmojiCodePoint(cp)) return false
            if (!isSkinTone(cp) && cp != 0xFE0F && cp != 0x200D && cp != 0x20E3) {
                sawEmoji = true
            }
            index += Character.charCount(cp)
        }
        return sawEmoji
    }

    /**
     * The single emoji in [text] when it has a WhatsApp-style animation, or
     * null. Only a message made of exactly one emoji animates, matching
     * WhatsApp.
     */
    fun singleLiveEmoji(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || countGraphemes(trimmed) != 1) return null
        if (!isEmojiOnly(trimmed)) return null
        return if (LiveEmojiEffects.containsKey(normalizeEmoji(trimmed))) trimmed else null
    }
}

private fun LiveEmojiEffect.glowColor(): Color? = when (this) {
    LiveEmojiEffect.HeartBeat, LiveEmojiEffect.Love -> Color(0xFFFF4D6D)
    LiveEmojiEffect.Fire -> Color(0xFFFF8A2B)
    LiveEmojiEffect.Sparkle -> Color(0xFFFFD54A)
    LiveEmojiEffect.Pray -> Color(0xFFFFF3C4)
    LiveEmojiEffect.Laugh, LiveEmojiEffect.Grin -> Color(0xFFFFD54A)
    else -> null
}

/**
 * The little burst of shapes WhatsApp throws around an animated emoji: hearts
 * for love, tears for crying, sparks for ✨, confetti for 🥳 and embers for 🔥.
 */
private enum class ParticleStyle { None, Hearts, Tears, Sparks, Confetti, Embers }

private fun LiveEmojiEffect.particleStyle(): ParticleStyle = when (this) {
    LiveEmojiEffect.HeartBeat, LiveEmojiEffect.Love, LiveEmojiEffect.Kiss -> ParticleStyle.Hearts
    LiveEmojiEffect.Cry, LiveEmojiEffect.Sad, LiveEmojiEffect.Plead -> ParticleStyle.Tears
    LiveEmojiEffect.Sparkle -> ParticleStyle.Sparks
    LiveEmojiEffect.Bounce -> ParticleStyle.Confetti
    LiveEmojiEffect.Fire -> ParticleStyle.Embers
    else -> ParticleStyle.None
}

private fun LiveEmojiEffect.particleColor(): Color = when (this) {
    LiveEmojiEffect.Cry, LiveEmojiEffect.Sad, LiveEmojiEffect.Plead -> Color(0xFF6EC6FF)
    LiveEmojiEffect.Fire -> Color(0xFFFFA233)
    LiveEmojiEffect.Sparkle -> Color(0xFFFFE066)
    LiveEmojiEffect.Bounce -> Color(0xFFFF8AC8)
    else -> Color(0xFFFF5C7A)
}

/** Deterministic [0,1) noise so a particle keeps its path across frames. */
private fun noise(index: Int, salt: Int): Float {
    val value = (index * 9301 + salt * 49297) % 233280
    return value / 233280f
}

private fun DrawScope.drawMiniHeart(center: Offset, radius: Float, color: Color) {
    drawCircle(color, radius = radius * 0.52f, center = Offset(center.x - radius * 0.5f, center.y - radius * 0.18f))
    drawCircle(color, radius = radius * 0.52f, center = Offset(center.x + radius * 0.5f, center.y - radius * 0.18f))
    val triangle = Path().apply {
        moveTo(center.x - radius * 0.98f, center.y)
        lineTo(center.x + radius * 0.98f, center.y)
        lineTo(center.x, center.y + radius * 1.35f)
        close()
    }
    drawPath(triangle, color)
}

private fun DrawScope.drawParticles(style: ParticleStyle, t: Float, color: Color) {
    if (style == ParticleStyle.None || t <= 0f || t >= 1f) return
    val count = 12
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val seedA = noise(i, 1)
        val seedB = noise(i, 7)
        val delay = seedB * 0.4f
        val local = ((t - delay) / (1f - delay)).coerceIn(0f, 1f)
        if (local <= 0f || local >= 1f) continue
        val fade = (1f - local).coerceIn(0f, 1f)
        val drift = (seedA - 0.5f) * w * 0.62f
        when (style) {
            ParticleStyle.Hearts -> {
                val x = w / 2f + drift + sin(local * PI.toFloat() * 3f + seedA * 8f) * 6f
                val y = h / 2f + h * 0.10f - local * h * 0.42f
                val r = h * 0.035f * (0.65f + seedB * 0.8f) * (0.6f + 0.6f * sin(local * PI.toFloat()))
                drawMiniHeart(Offset(x, y), r, color.copy(alpha = fade * 0.9f))
            }
            ParticleStyle.Tears -> {
                val x = w / 2f + drift * 0.7f
                val y = h / 2f + h * 0.05f + local * h * 0.44f
                val r = h * 0.02f * (0.6f + seedB) * (0.7f + 0.5f * local)
                drawCircle(color.copy(alpha = fade * 0.85f), radius = r, center = Offset(x, y))
            }
            ParticleStyle.Sparks -> {
                val angle = seedA * 2f * PI.toFloat()
                val distance = local * h * 0.46f
                val x = w / 2f + cos(angle) * distance
                val y = h / 2f + sin(angle) * distance
                val r = h * 0.014f * (0.5f + seedB) * (0.4f + 0.9f * sin(local * PI.toFloat()))
                drawCircle(color.copy(alpha = fade), radius = r, center = Offset(x, y))
            }
            ParticleStyle.Confetti -> {
                val x = w / 2f + drift + sin(local * PI.toFloat() * 2f + seedB * 6f) * 5f
                val y = h / 2f - h * 0.20f + local * h * 0.48f
                val side = h * 0.030f * (0.6f + seedA * 0.7f)
                drawRect(
                    color = color.copy(alpha = fade * 0.9f),
                    topLeft = Offset(x, y),
                    size = Size(side, side * 0.6f)
                )
            }
            ParticleStyle.Embers -> {
                val x = w / 2f + drift * 0.55f + sin(local * PI.toFloat() * 4f + seedA * 10f) * 4f
                val y = h / 2f + h * 0.16f - local * h * 0.44f
                val flicker = 0.55f + 0.45f * sin(local * PI.toFloat() * 6f + seedB * 8f)
                val r = h * 0.022f * (0.5f + seedA) * flicker
                drawCircle(color.copy(alpha = fade * flicker), radius = r, center = Offset(x, y))
            }
            ParticleStyle.None -> Unit
        }
    }
}

/**
 * A single emoji that plays its animation once, then rests. Tapping replays it
 * or stops it mid-flight, exactly like WhatsApp's animated emoji.
 */
@Composable
fun LiveEmoji(
    emoji: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = true,
    tapToToggle: Boolean = true,
    showGlow: Boolean = true
) {
    val normalised = remember(emoji) { normalizeEmoji(emoji) }
    val effect = LiveEmojiEffects[normalised]
    if (effect == null) {
        Text(text = emoji, fontSize = fontSize)
        return
    }

    var playing by remember(emoji) { mutableStateOf(autoPlay) }
    val progress = remember(emoji) { Animatable(if (autoPlay) 0f else 1f) }

    LaunchedEffect(emoji, playing) {
        if (playing) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = effect.durationMs, easing = LinearOutSlowInEasing)
            )
            playing = false
        } else if (progress.value < 1f) {
            progress.snapTo(1f)
        }
    }

    val sizeDp = with(LocalDensity.current) { fontSize.toDp() }
    val sizePx = with(LocalDensity.current) { sizeDp.toPx() }
    val interaction = remember { MutableInteractionSource() }
    val glow = effect.glowColor()
    val particles = effect.particleStyle()
    val particleColor = effect.particleColor()

    Box(
        modifier = modifier
            .then(
                if (tapToToggle) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null
                    ) { playing = !playing }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji,
            style = TextStyle(fontSize = fontSize, lineHeight = fontSize * 1.05f),
            modifier = Modifier
                // Glow and particles are painted behind the glyph without taking
                // part in layout, so a jumbo emoji keeps exactly its text size
                // (WhatsApp never pads a live emoji out to its effect bounds).
                .drawBehind {
                    val t = progress.value
                    if (glow != null && showGlow) {
                        val glowAlpha = 0.35f * sin(t * PI.toFloat())
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glow.copy(alpha = glowAlpha), Color.Transparent),
                                center = center,
                                radius = size.minDimension * 0.78f
                            ),
                            radius = size.minDimension * 0.78f,
                            center = center
                        )
                    }
                    if (showGlow) drawParticles(particles, t, particleColor)
                }
                .graphicsLayer {
                    // Reading the animation inside the layer keeps the emoji off
                    // the recomposition path: only the draw phase updates.
                    val transform = transformFor(effect, progress.value)
                    scaleX = transform.scaleX
                    scaleY = transform.scaleY
                    rotationZ = transform.rotation
                    translationX = transform.translationX / 100f * sizePx
                    translationY = transform.translationY / 100f * sizePx
                    alpha = transform.alpha
                }
        )
    }
}
