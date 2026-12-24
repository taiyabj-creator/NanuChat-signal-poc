package com.nanu.chat.signalpoc.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nanu.chat.signalpoc.NanuChatApp
import com.nanu.chat.signalpoc.R
import com.nanu.chat.signalpoc.ui.screen.CallActivity

/**
 * Keeps the process alive in the foreground while a call is connected so the
 * WebRTC peer connection and audio route survive the user leaving CallActivity.
 * The ongoing notification taps back into the call screen or ends the call.
 */
class CallService : Service() {

    companion object {
        const val CHANNEL_ID = "ongoing_calls"
        const val NOTIFICATION_ID = 9002
        const val ACTION_START = "com.nanu.chat.signalpoc.call.action.START"
        const val ACTION_HANGUP = "com.nanu.chat.signalpoc.call.action.HANGUP"

        fun start(context: Context) {
            val intent = Intent(context, CallService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? NanuChatApp ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_HANGUP) {
            app.container.callManager.hangup()
            stopSelf()
            return START_NOT_STICKY
        }
        val state = app.container.callManager.callState.value
        if (state == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val flagsPI = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openIntent = Intent(this, CallActivity::class.java).apply {
            action = CallActivity.ACTION_SHOW_CALL
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPI = PendingIntent.getActivity(this, 20, openIntent, flagsPI)
        val hangupIntent = Intent(this, CallService::class.java).setAction(ACTION_HANGUP)
        val hangupPI = PendingIntent.getService(this, 21, hangupIntent, flagsPI)
        val label = if (state.video) "NanuChat video call" else "NanuChat voice call"
        val text = if (state.phase == CallPhase.ACTIVE) {
            "${if (state.video) "Video" else "Voice"} call with ${state.peerName}"
        } else {
            "Calling ${state.peerName}…"
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(label)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openPI)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End call", hangupPI)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (state.video) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        } else {
            0
        }
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ongoing calls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active NanuChat voice and video calls"
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
