package com.garulf.overwatch.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class NetworkKind { WIFI, ETHERNET, NONE }

fun networkStatus(context: Context, scope: CoroutineScope): StateFlow<NetworkKind> {
    val status = MutableStateFlow(NetworkKind.NONE)
    scope.launch(Dispatchers.Default) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        status.value = kindOf(connectivity.getNetworkCapabilities(connectivity.activeNetwork))
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    status.value = kindOf(capabilities)
                }

                override fun onLost(network: Network) {
                    status.value = NetworkKind.NONE
                }
            },
        )
    }
    return status.asStateFlow()
}

private fun kindOf(capabilities: NetworkCapabilities?): NetworkKind = when {
    capabilities == null -> NetworkKind.NONE
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.ETHERNET
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
    else -> NetworkKind.NONE
}
