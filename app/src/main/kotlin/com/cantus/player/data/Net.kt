package com.cantus.player.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.cantus.player.CantusApplication

/** Decides whether Cantus may go online right now (the "Wi-Fi only" setting). */
object Net {
    /** True when the phone is on Wi-Fi (or a cable), not mobile data. */
    fun onWifi(context: Context = CantusApplication.app): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** False when "Wi-Fi only" is on and the phone is on mobile data. */
    fun allowed(): Boolean {
        val wifiOnly = runCatching { CantusApplication.store.data.value.settings.wifiOnly }.getOrDefault(false)
        return !wifiOnly || onWifi()
    }
}
