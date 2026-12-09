package com.garulf.overwatch.backup.share

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address

fun lanIpv4(context: Context): String? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = manager.activeNetwork ?: return null
    val addresses = manager.getLinkProperties(network)?.linkAddresses.orEmpty()
    return addresses.map { it.address }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { !it.isLoopbackAddress }
        ?.hostAddress
}
