package com.garulf.overwatch.backup.share

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val RESOLVE_TIMEOUT_MS = 3_000L

data class FoundTv(val serviceName: String, val name: String, val host: String, val port: Int, val deviceId: String?)

interface TvFinder {
    fun find(ownId: String): Flow<List<FoundTv>>
}

internal fun mergeFound(current: List<FoundTv>, found: FoundTv, ownId: String): List<FoundTv> {
    val others = current.filterNot { it.serviceName == found.serviceName }
    val kept = if (found.deviceId == ownId) others else others + found
    return kept.sortedBy { it.name.lowercase() }
}

private sealed interface Discovery {
    data class Found(val info: NsdServiceInfo) : Discovery
    data class Lost(val serviceName: String) : Discovery
}

class NsdTvFinder(context: Context, private val type: String = SHARE_SERVICE_TYPE) : TvFinder {
    private val manager = context.getSystemService(NsdManager::class.java)

    override fun find(ownId: String): Flow<List<FoundTv>> = callbackFlow {
        val events = Channel<Discovery>(Channel.UNLIMITED)
        val control = DiscoveryControl(manager)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = control.started(this)
            override fun onServiceFound(info: NsdServiceInfo) {
                events.trySend(Discovery.Found(info))
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                events.trySend(Discovery.Lost(info.serviceName))
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = control.failed(this)
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        control.begin(listener)
        try {
            manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: IllegalArgumentException) {
            control.failed(listener)
        }
        var tvs = emptyList<FoundTv>()
        launch {
            for (event in events) {
                tvs = when (event) {
                    is Discovery.Found -> withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolve(event.info) }?.let { mergeFound(tvs, it, ownId) } ?: tvs
                    is Discovery.Lost -> tvs.filterNot { it.serviceName == event.serviceName }
                }
                trySend(tvs)
            }
        }
        awaitClose {
            events.close()
            control.stop()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo): FoundTv? =
        suspendCancellableCoroutine { continuation ->
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(info.toFoundTv())
                }
            }
            continuation.invokeOnCancellation { stopResolving(listener) }
            try {
                manager.resolveService(info, listener)
            } catch (_: IllegalArgumentException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private fun stopResolving(listener: NsdManager.ResolveListener) {
        if (Build.VERSION.SDK_INT < 34) return
        try {
            manager.stopServiceResolution(listener)
        } catch (_: IllegalArgumentException) {
        }
    }
}

private fun NsdServiceInfo.toFoundTv(): FoundTv? {
    val address = preferIpv4(addresses()) ?: return null
    val id = attributes[ID_ATTRIBUTE]?.toString(Charsets.UTF_8)
    return FoundTv(serviceName, serviceName.removePrefix("Overwatch "), address.hostAddress ?: return null, port, id)
}

@Suppress("DEPRECATION")
private fun NsdServiceInfo.addresses(): List<InetAddress> =
    if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)

private fun preferIpv4(addresses: List<InetAddress>): InetAddress? =
    addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()

/** Stops discovery only once a listener is active; a stop before the start callback waits for it. */
private class DiscoveryControl(private val manager: NsdManager) {
    private var listener: NsdManager.DiscoveryListener? = null
    private var active = false

    @Synchronized
    fun begin(which: NsdManager.DiscoveryListener) {
        listener = which
    }

    @Synchronized
    fun started(which: NsdManager.DiscoveryListener) {
        if (listener === which) active = true else halt(which)
    }

    @Synchronized
    fun failed(which: NsdManager.DiscoveryListener) {
        if (listener === which) listener = null
    }

    @Synchronized
    fun stop() {
        val current = listener
        val wasActive = active
        listener = null
        active = false
        if (current != null && wasActive) halt(current)
    }

    private fun halt(which: NsdManager.DiscoveryListener) {
        try {
            manager.stopServiceDiscovery(which)
        } catch (_: IllegalArgumentException) {
        }
    }
}
