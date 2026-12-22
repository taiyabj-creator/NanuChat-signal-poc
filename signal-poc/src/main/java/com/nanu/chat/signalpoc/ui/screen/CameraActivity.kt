package com.nanu.chat.signalpoc.ui.screen

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity

/**
 * Full-screen host for the WhatsApp-style in-app camera.
 *
 * A Dialog window is always clamped by the window manager to the app's
 * available height, leaving the bottom navigation area uncovered. A dedicated
 * edge-to-edge activity with a fullscreen theme gets the whole physical
 * display, exactly like WhatsApp's camera.
 */
class CameraActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                WhatsAppCameraScreen(
                    initialHd = intent.getBooleanExtra(EXTRA_HD, false),
                    onClose = {
                        setResult(RESULT_CANCELED)
                        finish()
                    },
                    onSend = { uri, hd, kind ->
                        setResult(
                            RESULT_OK,
                            Intent()
                                .putExtra(EXTRA_URI, uri.toString())
                                .putExtra(EXTRA_HD, hd)
                                .putExtra(EXTRA_KIND, kind)
                        )
                        finish()
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    companion object {
        const val EXTRA_HD = "camera_hd"
        const val EXTRA_URI = "camera_uri"
        const val EXTRA_KIND = "camera_kind"
        const val KIND_PHOTO = "photo"
        const val KIND_VIDEO = "video"
        const val KIND_VIDEO_NOTE = "video_note"
    }
}
