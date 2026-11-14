package com.nanu.chat.signalpoc

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.nanu.chat.signalpoc.ui.nav.NanuNavHost
import com.nanu.chat.signalpoc.ui.theme.NanuChatTheme

/**
 * Compose host. The old LoginActivity/ChatActivity remain in the manifest as a
 * rollback path but are no longer reachable from the launcher.
 *
 * A message notification carries the sender id so a tap lands directly in that
 * conversation instead of the list.
 */
class MainActivity : ComponentActivity() {

    /** Peer to open after a notification tap, consumed by the nav graph. */
    private val pendingPeerId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as NanuChatApp).container

        pendingPeerId.value = intent.peerIdFromNotification()

        // Edge-to-edge with light icons: the app is always dark, so the system
        // bars must never fall back to dark glyphs on a dark background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            NanuChatTheme {
                NanuNavHost(
                    container = container,
                    openPeerId = pendingPeerId.value,
                    onPeerOpened = { pendingPeerId.value = null }
                )
            }
        }
    }

    /**
     * The activity is singleTop in the manifest, so a tap while the app is
     * already open arrives here instead of onCreate.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingPeerId.value = intent.peerIdFromNotification()
    }

    private fun Intent.peerIdFromNotification(): Long? {
        if (!getBooleanExtra("open_conversation", false)) return null
        val peerId = getLongExtra("peer_id", 0L)
        return peerId.takeIf { it > 0 }
    }
}
