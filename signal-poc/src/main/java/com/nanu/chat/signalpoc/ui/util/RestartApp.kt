package com.nanu.chat.signalpoc.ui.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Relaunches the process so a staged restore is applied at startup.
 *
 * Restore staging deliberately does not touch the open databases: the new
 * files are swapped in by [com.nanu.chat.signalpoc.NanuChatApp.onCreate]
 * before the container opens them.
 *
 * The relaunch goes through [RestartBridgeActivity], which lives in its own
 * process. A plain `startActivity` from the dying process is dropped by the
 * Activity Manager; a bridge process survives the main process exit, waits for
 * it to die, and then starts the launcher activity fresh.
 */
fun restartApp(context: Context) {
    val bridge = Intent(context, RestartBridgeActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    context.startActivity(bridge)
    Runtime.getRuntime().exit(0)
}

/**
 * Invisible activity in the `:restart` process. It waits briefly for the old
 * main process to exit, then launches [com.nanu.chat.signalpoc.MainActivity].
 */
class RestartBridgeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        if (launch == null) {
            finish()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(launch)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }, 700L)
    }
}
