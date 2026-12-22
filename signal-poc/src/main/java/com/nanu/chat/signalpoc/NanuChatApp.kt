package com.nanu.chat.signalpoc

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.nanu.chat.signalpoc.backup.BackupManager

/**
 * Application entry point. Holds the process-wide [AppContainer] so screens
 * share one API client, one Signal store and one local message database.
 */
class NanuChatApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        // The restore bridge runs in its own process and must not open the
        // databases or try to apply the pending restore itself.
        if (currentProcessName()?.endsWith(":restart") == true) return

        // A restore stages its files and asks for a restart. Apply it here,
        // before AppContainer opens any SQLCipher handle, so the database files
        // can be replaced safely.
        val restored = runCatching { BackupManager(this).applyPendingRestoreIfAny() }
            .onFailure { Log.e("NanuChatApp", "restore apply failed", it) }
            .getOrDefault(false)
        if (restored) {
            Log.i("NanuChatApp", "Restored conversation backup from staging")
        }

        container = AppContainer(this)
        registerLifecycleTracking()
        warmUpDatabase()

        // A restore replaces the Signal identity keys with the ones from the
        // backup. Re-publish them so peers fetch the key that actually matches
        // the restored sessions; otherwise inbound messages fail to decrypt.
        if (restored) {
            Thread {
                runCatching { container.signal.ensureRegistered(container.api) }
                    .onFailure { Log.w("NanuChatApp", "post-restore key republish failed", it) }
            }.start()
        }
    }

    private fun currentProcessName(): String? =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            runCatching {
                val pid = android.os.Process.myPid()
                val am = getSystemService(ActivityManager::class.java)
                am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
            }.getOrNull()
        }

    /**
     * Foreground state drives notification suppression: a push for the chat the
     * user is currently reading must not post a banner. Only started/stopped
     * are meaningful here; the rest are required by the interface.
     */
    private fun registerLifecycleTracking() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = container.onActivityStarted()
            override fun onActivityStopped(activity: Activity) = container.onActivityStopped()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /**
     * Opening the SQLCipher database derives a key from the Android Keystore,
     * which is far too slow for the main thread. Do it once at startup so the
     * first Compose frame does not block. Push registration is retried here too
     * so a device that was offline at login still becomes reachable.
     */
    private fun warmUpDatabase() {
        Thread {
            try {
                container.chatDb.messageDao().maxServerId()
            } catch (t: Throwable) {
                Log.w("NanuChatApp", "database warm-up failed", t)
            }
            container.syncDeviceToken()

            // Begin the message catch-up here, in parallel with UI startup, so
            // a conversation that was closed when a message arrived is already
            // populated by the time the chat composes. Signed-out launches skip
            // it (no session means the call would only fail).
            if (container.api.hasSession()) {
                // Re-publish this device's keys on every launch. A reinstall or
                // a move to a different server leaves stale keys behind; the
                // server now re-pins the identity, so this heals signature
                // mismatches without forcing the user to sign out first.
                runCatching { container.signal.ensureRegistered(container.api) }
                    .onFailure { Log.w("NanuChatApp", "startup key republish failed", it) }
                runCatching { container.chatRepository.prewarm() }
                    .onFailure { Log.w("NanuChatApp", "catch-up prewarm failed", it) }
            }
        }.start()
    }
}
