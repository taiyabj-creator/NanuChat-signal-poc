package com.nanu.chat.signalpoc.ui.signal.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Blocks screenshots and screen recordings (and blanks the recent-apps
 * thumbnail) while [secure] is true.
 *
 * Sets FLAG_SECURE on both the Compose dialog window hosting the composable
 * and the underlying Activity window. Securing only the dialog left the
 * activity's surface visible to the system screenshot/recorder compositor in
 * some paths, so view-once media could still leak. The flags are cleared when
 * the composable leaves composition.
 */
@Composable
fun SecureWindowEffect(secure: Boolean) {
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    DisposableEffect(secure, view, activity) {
        val dialogWindow = (view as? DialogWindowProvider)
            ?.window
            ?: (view.parent as? DialogWindowProvider)?.window
        val activityWindow = activity?.window
        if (secure) {
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (activityWindow != null && activityWindow !== dialogWindow) {
                activityWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {
            if (secure) {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (activityWindow != null && activityWindow !== dialogWindow) {
                    activityWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }
}
