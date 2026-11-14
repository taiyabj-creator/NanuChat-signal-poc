package com.nanu.chat.signalpoc

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log

/**
 * Application entry point. Holds the process-wide [AppContainer] so screens
 * share one API client, one Signal store and one local message database.
 */
class NanuChatApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        registerLifecycleTracking()
        warmUpDatabase()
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
        }.start()
    }
}
