package com.nanu.chat.signalpoc.ui.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Helpers behind the composer's "Location" and "Contact" attachment options.
 *
 * Everything here is local: the coordinates or the contact card are encoded by
 * [com.nanu.chat.signalpoc.data.SpecialMessage] into the normal encrypted text
 * body, so the server never learns that a message is a location or a contact.
 */
object LocationSharing {

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Best available fix without waking the GPS: the newest last-known point
     * across GPS, network and passive providers. Sharing a stale-but-recent
     * point is what the "send my current location" button needs; a live
     * subscription would keep a wakelock for a single message.
     */
    fun lastKnown(context: Context): Pair<Double, Double>? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        val newest = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        return newest?.let { it.latitude to it.longitude }
    }

    /** Opens the system maps app at the shared point. */
    fun openInMaps(context: Context, latitude: Double, longitude: Double) {
        val label = Uri.encode("Shared location")
        val geo = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($label)")
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, geo))
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://maps.google.com/?q=$latitude,$longitude")
                    )
                )
            }
        }
    }

    /**
     * Best available fix: a cached last-known point when present, otherwise a
     * single fresh network/GPS fix. WhatsApp's "send my current location"
     * should not silently fail on a device that has never cached a point, so
     * the request is bounded to a few seconds and degrades to null.
     */
    suspend fun current(context: Context): Pair<Double, Double>? {
        lastKnown(context)?.let { return it }
        if (!hasLocationPermission(context)) return null
        requestSingle(context, LocationManager.NETWORK_PROVIDER)?.let { return it }
        return requestSingle(context, LocationManager.GPS_PROVIDER)
    }

    private suspend fun requestSingle(
        context: Context,
        provider: String,
        timeoutMs: Long = 7_000
    ): Pair<Double, Double>? = withContext(Dispatchers.Main) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null
        if (!runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)) {
            return@withContext null
        }
        suspendCancellableCoroutine { continuation ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (continuation.isActive) {
                        runCatching { manager.removeUpdates(this) }
                        continuation.resume(location.latitude to location.longitude)
                    }
                }
                // Required on older APIs; unused.
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            val timeout = Runnable {
                if (continuation.isActive) {
                    runCatching { manager.removeUpdates(listener) }
                    continuation.resume(null)
                }
            }
            continuation.invokeOnCancellation {
                runCatching { manager.removeUpdates(listener) }
            }
            runCatching {
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                Handler(Looper.getMainLooper()).postDelayed(timeout, timeoutMs)
            }.onFailure {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    /** Reads the contact picked from the system contacts UI as (name, phone). */
    fun readContact(context: Context, uri: Uri?): Pair<String, String>? {
        if (uri == null) return null
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val name = cursor.getString(0)?.trim().orEmpty()
                val phone = cursor.getString(1)?.trim().orEmpty()
                if (name.isEmpty() && phone.isEmpty()) null else name to phone
            }
        }.getOrNull()
    }

    /** Opens the dialer with the shared number. */
    fun callContact(context: Context, phone: String) {
        if (phone.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")))
        }
    }
}
