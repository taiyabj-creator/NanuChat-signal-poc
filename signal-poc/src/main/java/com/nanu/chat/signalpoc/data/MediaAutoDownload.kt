package com.nanu.chat.signalpoc.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager

/**
 * WhatsApp-style "Media auto-download" policy.
 *
 * WhatsApp lets the user pick, per network type, whether incoming media should
 * be fetched automatically. The defaults here are the safe ones the owner asked
 * for: nothing downloads until the user opts in, so a fresh install never
 * spends mobile data by surprise.
 */
object MediaAutoDownload {

    /**
     * Whether the current connection is allowed to auto-download media.
     *
     * Wi-Fi and Ethernet count as Wi-Fi; cellular counts as either "mobile data"
     * or "roaming" depending on the radio state. Unknown transports (VPN keeps
     * its underlying transport, so this is rare) fall back to Wi-Fi.
     */
    fun allowed(
        context: Context,
        wifi: Boolean,
        mobile: Boolean,
        roaming: Boolean
    ): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false

        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                if (isRoaming(context)) roaming else mobile
            }
            else -> wifi
        }
    }

    private fun isRoaming(context: Context): Boolean = try {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        tm?.isNetworkRoaming == true
    } catch (e: Exception) {
        false
    }
}
