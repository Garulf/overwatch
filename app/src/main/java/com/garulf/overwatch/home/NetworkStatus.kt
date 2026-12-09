package com.garulf.overwatch.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NetworkKind { WIFI, ETHERNET, NONE }

fun networkStatus(context: Context): StateFlow<NetworkKind> {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val status = MutableStateFlow(kindOf(connectivity.getNetworkCapabilities(connectivity.activeNetwork)))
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
    return status.asStateFlow()
}

private fun kindOf(capabilities: NetworkCapabilities?): NetworkKind = when {
    capabilities == null -> NetworkKind.NONE
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.ETHERNET
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
    else -> NetworkKind.NONE
}
