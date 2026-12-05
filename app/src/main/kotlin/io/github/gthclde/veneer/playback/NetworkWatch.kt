package io.github.gthclde.veneer.playback

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the device has a network that reaches the internet at all: false in airplane mode or
 * without signal (issue #81). "Validated" is not required: where Android's own connection check
 * is blocked, YouTube may still work, and the player must not refuse to try.
 */
class NetworkWatch(private val connectivity: ConnectivityManager) {
    private val _online = MutableStateFlow(current())
    val online: StateFlow<Boolean> = _online

    init {
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                _online.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }

            override fun onLost(network: Network) {
                _online.value = current()
            }
        })
    }

    private fun current(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        return connectivity.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
}
