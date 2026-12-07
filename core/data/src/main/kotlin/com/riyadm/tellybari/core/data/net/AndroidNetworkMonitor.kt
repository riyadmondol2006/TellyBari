package com.riyadm.tellybari.core.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.model.NetworkMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Online = the default network has the INTERNET capability. "Validated" is deliberately not required: many TV
 * boxes and captive networks never validate but still stream fine.
 */
class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val state = MutableStateFlow(currentlyOnline())
    override val isOnline: StateFlow<Boolean> = state.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            state.value = true
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            state.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        override fun onLost(network: Network) {
            state.value = currentlyOnline()
        }

        override fun onUnavailable() {
            state.value = false
        }
    }

    init {
        try {
            connectivity?.registerDefaultNetworkCallback(callback)
        } catch (e: RuntimeException) {
            // Some OEM builds throw when too many callbacks exist; fall back to the initial snapshot.
            DataLog.w("Network", "could not register network callback", e)
        }
    }

    private fun currentlyOnline(): Boolean {
        val cm = connectivity ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
