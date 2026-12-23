package com.nanu.chat.signalpoc.ui.component

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.nanu.chat.signalpoc.AppContainer

/**
 * Thin wrapper around the platform haptic constants WhatsApp uses:
 * CLOCK_TICK for subtle selection ticks, VIRTUAL_KEY for action taps and the
 * segment tick (0x1a) for continuous gestures such as swipe/reply and capture.
 *
 * Ordinary cues respect Settings > Notifications > Vibration. Compulsory cues
 * (reacting to a message, arming swipe-to-reply) fire even when it is off.
 */
class WaHaptics(private val view: View) {
    private val prefs = view.context.applicationContext
        .getSharedPreferences(AppContainer.SESSION_PREFS, Context.MODE_PRIVATE)

    private fun enabled(): Boolean =
        prefs.getBoolean(AppContainer.KEY_VIBRATION, true)

    /** Subtle selection tick. */
    fun tick() {
        if (enabled()) perform(HapticFeedbackConstants.CLOCK_TICK, 8L)
    }

    /** Action tap (send, attachment, long-press). */
    fun key() {
        if (enabled()) perform(HapticFeedbackConstants.VIRTUAL_KEY, 12L)
    }

    fun longPress() {
        if (enabled()) perform(HapticFeedbackConstants.LONG_PRESS, 20L)
    }

    /** Continuous gesture segment tick. */
    fun segment() {
        if (enabled()) perform(SEGMENT_FREQUENT_TICK, 6L)
    }

    /**
     * Reaction haptic. Compulsory: fires even when the app's vibration toggle
     * is off, like WhatsApp acknowledging a reaction on someone's message.
     */
    fun reaction() {
        perform(HapticFeedbackConstants.VIRTUAL_KEY, 14L, compulsory = true)
    }

    /**
     * Haptic the instant a swipe crosses the reply threshold. Compulsory for
     * the same reason: the user needs the physical cue that releasing sends a
     * reply.
     */
    fun swipeReply() {
        perform(SEGMENT_FREQUENT_TICK, 12L, compulsory = true)
    }

    private fun perform(constant: Int, fallbackMs: Long, compulsory: Boolean = false) {
        val ok = runCatching {
            if (compulsory) {
                // Ignore the system touch-haptics switch for the cues that must
                // always be felt. The constant fallback covers older APIs.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                    view.performHapticFeedback(
                        constant,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                    )
                } else {
                    view.performHapticFeedback(constant)
                }
            } else {
                view.performHapticFeedback(constant)
            }
        }.getOrDefault(false)
        if (!ok) vibrate(fallbackMs)
    }

    /**
     * Direct vibrator fallback for devices where View.performHapticFeedback
     * is a no-op (some OEM builds on Android 10/13) or returns false for an
     * unknown constant. Requires android.permission.VIBRATE.
     */
    private fun vibrate(ms: Long) {
        runCatching {
            val context = view.context.applicationContext
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager =
                    context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        }
    }

    private companion object {
        // HapticFeedbackConstants.SEGMENT_FREQUENT_TICK (26); literal keeps it
        // compiling against older SDK stubs while working on API 34+.
        const val SEGMENT_FREQUENT_TICK = 26
    }
}

@Composable
fun rememberWaHaptics(): WaHaptics {
    val view = LocalView.current
    return remember(view) { WaHaptics(view) }
}
