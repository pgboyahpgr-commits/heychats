package com.heychats.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Network state helpers used to honour the "Wi-Fi only" download setting. */
object Network {

    private fun caps(context: Context): NetworkCapabilities? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val network = cm.activeNetwork ?: return null
        return cm.getNetworkCapabilities(network)
    }

    fun isOnline(context: Context): Boolean {
        val c = caps(context) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** True on Wi-Fi or Ethernet (a tethered/USB link counts as unmetered too). */
    fun isUnmetered(context: Context): Boolean {
        val c = caps(context) ?: return false
        return c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
