package com.nanu.chat.signalpoc.ui.component

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Thin wrapper around the platform haptic constants WhatsApp uses:
 * CLOCK_TICK for subtle selection ticks, VIRTUAL_KEY for action taps and the
 * segment tick (0x1a) for continuous gestures such as swipe/reply and capture.
 */
class WaHaptics(private val view: View) {
    fun tick() {
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    fun key() {
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    }

    fun longPress() {
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    }

    fun segment() {
        // HapticFeedbackConstants.SEGMENT_FREQUENT_TICK (26), used by WhatsApp's
        // own widgets; literal keeps it working on older API levels.
        runCatching { view.performHapticFeedback(26) }
    }
}

@Composable
fun rememberWaHaptics(): WaHaptics {
    val view = LocalView.current
    return remember(view) { WaHaptics(view) }
}
