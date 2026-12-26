package com.nanu.chat.signalpoc

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.util.Log
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.backup.BackupScheduler
import com.nanu.chat.signalpoc.ui.component.AppLockScreen
import com.nanu.chat.signalpoc.ui.nav.NanuNavHost
import com.nanu.chat.signalpoc.ui.theme.NanuChatTheme
import com.nanu.chat.signalpoc.ui.theme.ThemeMode
import com.nanu.chat.signalpoc.ui.theme.WallpaperImage
import com.nanu.chat.signalpoc.ui.util.BiometricAuth

/**
 * Compose host. The old LoginActivity/ChatActivity remain in the manifest as a
 * rollback path but are no longer reachable from the launcher.
 *
 * A message notification carries the sender id so a tap lands directly in that
 * conversation instead of the list.
 */
class MainActivity : FragmentActivity() {

    /** Peer to open after a notification tap, consumed by the nav graph. */
    private val pendingPeerId = mutableStateOf<Long?>(null)

    /** Text/links shared into the app from another app, consumed by the nav graph. */
    private val pendingShareText = mutableStateOf<String?>(null)

    /**
     * Android 13+ drops every notification from an app that has not been
     * granted POST_NOTIFICATIONS at runtime. Declaring the permission in the
     * manifest is not enough, so ask once per install; the system handles
     * "already granted" and "permanently denied" without showing a dialog.
     */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    /**
     * Wall-clock (elapsedRealtime) when the activity last left the foreground.
     * Zero while the app is visible, so a resume that never went through
     * onStop can never re-lock the app.
     */
    private var backgroundedAt = 0L

    /**
     * Guards the automatic biometric prompt so it fires once per foreground
     * entry. Cancelling leaves the lock screen's Unlock button for a retry;
     * backgrounding and reopening the app resets this in onStop so the
     * fingerprint prompt comes first again.
     */
    private var autoUnlockPrompted = false

    /**
     * True while the biometric prompt or system credential activity we launched
     * is on top of MainActivity. That external screen stops and restarts
     * MainActivity; during that detour the stop must not count as backgrounding
     * (which would re-lock on return with "Immediately" and would re-arm the
     * auto prompt before the result clears the lock). Both the auto prompt and
     * the lock screen's Unlock button go through [promptUnlock] so this guard
     * covers both.
     */
    private var unlockPromptInFlight = false

    /**
     * Result of the system PIN/pattern/password screen. A correct credential
     * returns RESULT_OK and unlocks exactly once; cancelling leaves the lock
     * screen's Unlock button as the retry path without re-prompting in a loop.
     */
    private val deviceCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val container = (application as NanuChatApp).container
        unlockPromptInFlight = false
        Log.d("NanuLock", "device credential result=${result.resultCode}")
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            container.setAppLocked(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as NanuChatApp).container

        // A cold start with App lock on always starts locked. The flag lives in
        // the container, so a rotation keeps the lock instead of re-showing the
        // conversation list.
        if (savedInstanceState == null && container.appLockEnabled.value) {
            container.setAppLocked(true)
        }

        requestNotificationPermission()

        // Stable per-install id used for the server-side identity key and FCM
        // token. Resolving it here also persists it for the background worker.
        DeviceIdentity.of(this)

        // Daily encrypted backup. WorkManager owns the cadence and keeps it
        // across reboots and updates.
        BackupScheduler.schedule(this)

        handleIntent(intent)

        // Edge-to-edge: system-bar glyphs follow the active theme, so they are
        // configured inside the composition once the persisted mode is known.
        setContent {
            val themeMode by container.themeMode.collectAsStateWithLifecycle()
            val wallpaper by container.wallpaper.collectAsStateWithLifecycle()
            val customWallpaper by container.customWallpaper.collectAsStateWithLifecycle()
            val wallpaperAmoled by container.wallpaperAmoled.collectAsStateWithLifecycle()
            val chatTheme by container.chatTheme.collectAsStateWithLifecycle()
            val appLockEnabled by container.appLockEnabled.collectAsStateWithLifecycle()
            val appLocked by container.appLocked.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = when (themeMode) {
                ThemeMode.System -> systemDark
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val wallpaperImage = remember(customWallpaper, wallpaperAmoled) {
                customWallpaper?.let { WallpaperImage(it, wallpaperAmoled) }
            }

            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (dark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            NanuChatTheme(
                darkTheme = dark,
                wallpaper = wallpaper,
                wallpaperImage = wallpaperImage,
                chatTheme = chatTheme
            ) {
                if (appLockEnabled && appLocked) {
                    // Nothing behind the gate is composed, so the conversation
                    // list cannot be seen in the recents thumbnail.
                    AppLockScreen(
                        onUnlock = { promptUnlock() }
                    )
                } else {
                    NanuNavHost(
                        container = container,
                        openPeerId = pendingPeerId.value,
                        onPeerOpened = { pendingPeerId.value = null },
                        shareText = pendingShareText.value,
                        onShareHandled = { pendingShareText.value = null }
                    )
                }
            }
        }
    }

    /**
     * Whenever the app opens while locked, land straight on the biometric
     * prompt instead of waiting for the Unlock button. onResume runs after
     * onCreate (cold start) and after onStart (returning from background, where
     * the timeout may have re-locked the app), so both paths show the prompt
     * before any content is composed.
     */
    override fun onResume() {
        super.onResume()
        val container = (application as NanuChatApp).container
        Log.d("NanuLock", "onResume enabled=${container.appLockEnabled.value} locked=${container.appLocked.value} prompted=$autoUnlockPrompted inFlight=$unlockPromptInFlight")
        if (container.appLockEnabled.value && container.appLocked.value &&
            !autoUnlockPrompted && !unlockPromptInFlight
        ) {
            autoUnlockPrompted = true
            promptUnlock()
        }
    }

    /** Launches the biometric or device-credential prompt with in-flight tracking. */
    private fun promptUnlock() {
        if (unlockPromptInFlight) return
        val container = (application as NanuChatApp).container
        autoUnlockPrompted = true
        Log.d("NanuLock", "promptUnlock start biometric=${BiometricAuth.hasBiometric(this)} secure=${BiometricAuth.isDeviceSecure(this)}")
        if (BiometricAuth.hasBiometric(this)) {
            unlockPromptInFlight = true
            BiometricAuth.authenticateBiometric(
                this,
                "Unlock NanuChat",
                "Confirm it's you",
                "Use password",
                onSuccess = {
                    unlockPromptInFlight = false
                    container.setAppLocked(false)
                },
                onNegative = {
                    unlockPromptInFlight = false
                    promptDeviceCredential()
                },
                onCancel = {
                    unlockPromptInFlight = false
                }
            )
            return
        }
        promptDeviceCredential()
    }

    /** Shows the system PIN/pattern/password screen and awaits its result. */
    private fun promptDeviceCredential() {
        val container = (application as NanuChatApp).container
        val intent = if (BiometricAuth.isDeviceSecure(this)) {
            BiometricAuth.deviceCredentialIntent(
                this,
                "Unlock NanuChat",
                "Confirm it's you"
            )
        } else {
            null
        }
        if (intent == null) {
            // No credential configured at all: locking is not enforceable.
            unlockPromptInFlight = false
            container.setAppLocked(false)
            return
        }
        unlockPromptInFlight = true
        Log.d("NanuLock", "device credential launch")
        deviceCredentialLauncher.launch(intent)
    }

    /**
     * Relocks after the app has been in the background for longer than the
     * configured timeout. "Immediately" (0 ms) therefore relocks on any stop.
     */
    override fun onStart() {
        super.onStart()
        val container = (application as NanuChatApp).container
        if (container.appLockEnabled.value && !container.appLocked.value && backgroundedAt > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - backgroundedAt
            if (elapsed >= container.appLockTimeoutMs.value) {
                container.setAppLocked(true)
            }
        }
        backgroundedAt = 0L
    }

    override fun onStop() {
        super.onStop()
        Log.d("NanuLock", "onStop inFlight=$unlockPromptInFlight prompted=$autoUnlockPrompted")
        // The system credential activity we launched stops MainActivity too.
        // That is not the user leaving the app: keep the auto-prompt guard and
        // the background timestamp intact so the callback can finish unlocking.
        if (unlockPromptInFlight) return
        backgroundedAt = SystemClock.elapsedRealtime()
        autoUnlockPrompted = false
    }

    /**
     * The activity is singleTop in the manifest, so a tap while the app is
     * already open arrives here instead of onCreate.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        pendingPeerId.value = intent.peerIdFromNotification()

        // Shared text/links from Facebook, Instagram, browsers, etc. The
        // intent filter only accepts text/plain, but some apps leave the type
        // null, so fall back to reading EXTRA_TEXT regardless.
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                if (!shared.isNullOrBlank()) pendingShareText.value = shared.trim()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val shared = intent.getStringArrayListExtra(Intent.EXTRA_TEXT)?.firstOrNull()
                if (!shared.isNullOrBlank()) pendingShareText.value = shared.trim()
            }
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri ->
                    if (uri.scheme == "http" || uri.scheme == "https") {
                        pendingShareText.value = uri.toString()
                    }
                }
            }
        }
    }

    private fun Intent.peerIdFromNotification(): Long? {
        if (!getBooleanExtra("open_conversation", false)) return null
        val peerId = getLongExtra("peer_id", 0L)
        return peerId.takeIf { it > 0 }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
