package com.example.musifly.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class OfflineConnectivity private constructor(context: Context) {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private fun connected(): Boolean {
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    private val mutableOnline = MutableStateFlow(connected())
    val isOnline = mutableOnline.asStateFlow()
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            mutableOnline.value = connected()
        }
        override fun onLost(network: Network) { mutableOnline.value = connected() }
        override fun onAvailable(network: Network) { mutableOnline.value = connected() }
    }
    init { manager.registerDefaultNetworkCallback(callback) }

    companion object {
        @Volatile private var instance: OfflineConnectivity? = null
        fun get(context: Context): OfflineConnectivity = instance ?: synchronized(this) {
            instance ?: OfflineConnectivity(context).also { instance = it }
        }
    }
}
