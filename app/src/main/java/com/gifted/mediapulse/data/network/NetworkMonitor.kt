package com.gifted.mediapulse.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import java.util.Collections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NetworkMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val availableNetworks = Collections.synchronizedSet(HashSet<Network>())

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val caps = connectivityManager?.getNetworkCapabilities(network)
            if (caps != null && hasUsableInternet(caps)) {
                availableNetworks.add(network)
            } else {
                availableNetworks.remove(network)
            }
            refreshState()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (hasUsableInternet(networkCapabilities)) {
                availableNetworks.add(network)
            } else {
                availableNetworks.remove(network)
            }
            refreshState()
        }

        override fun onLost(network: Network) {
            availableNetworks.remove(network)
            refreshState()
        }

        override fun onUnavailable() {
            availableNetworks.clear()
            _isOnline.value = false
        }
    }

    init {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    fun isCurrentlyOnline(): Boolean {
        val live = checkCurrentConnectivity()
        _isOnline.value = live
        return live
    }

    private fun refreshState() {
        _isOnline.value = checkCurrentConnectivity() || availableNetworks.isNotEmpty()
    }

    private fun checkCurrentConnectivity(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return hasUsableInternet(caps)
    }

    private fun hasUsableInternet(caps: NetworkCapabilities): Boolean {
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val notSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
        return hasInternet && notSuspended
    }
}
