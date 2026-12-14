package com.garulf.overwatch.backup.share

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import java.net.Inet4Address

fun lanIpv4(context: Context): String? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = manager.activeNetwork ?: return null
    return manager.getLinkProperties(network)?.lanIpv4()
}

fun LinkProperties.lanIpv4(): String? = linkAddresses.map { it.address }
    .filterIsInstance<Inet4Address>()
    .firstOrNull { !it.isLoopbackAddress }
    ?.hostAddress
