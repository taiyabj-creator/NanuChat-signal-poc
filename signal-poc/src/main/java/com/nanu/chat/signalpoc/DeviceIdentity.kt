package com.nanu.chat.signalpoc

import android.content.Context
import android.provider.Settings
import android.util.Base64
import java.security.MessageDigest

/**
 * Stable per-installation identifier used to key this device's Signal identity
 * on the server (`device_identity_keys.device_id`) and its FCM token.
 *
 * It is derived from `ANDROID_ID` rather than generated randomly so that a
 * reinstall on the same physical device maps back to the same row, which is what
 * lets the server *replace* the identity key instead of treating the install as
 * a new device. `ANDROID_ID` is stable for the lifetime of the app signing key
 * on the device and is not a hardware serial.
 *
 * The raw value is hashed so the server never stores a device-scoped system
 * identifier verbatim.
 */
object DeviceIdentity {

    private const val PREFS = "nanuchat_prefs"
    private const val KEY_DEVICE_ID = "device_id"

    fun of(context: Context): String {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }

        val androidId = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown-device"
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(androidId.toByteArray(Charsets.UTF_8))
        val id = Base64.encodeToString(hash, Base64.NO_WRAP)

        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }
}
