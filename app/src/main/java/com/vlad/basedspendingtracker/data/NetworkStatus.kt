package com.vlad.basedspendingtracker.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Whether the phone has a network right now. Used before group actions that
 * run on the server (create, join, leave...), so offline they fail at once
 * with a clear message instead of a long spinner.
 */
class NetworkStatus(context: Context) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    fun isOnline(): Boolean {
        val cm = connectivity ?: return true // Can't tell: let the call try
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/** A server action was attempted with no network. */
class OfflineException : Exception("Offline")
