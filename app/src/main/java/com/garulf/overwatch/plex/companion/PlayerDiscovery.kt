package com.garulf.overwatch.plex.companion

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.plex.isPrivateAddress
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val SEARCH_PORT = 32412
private const val ANNOUNCE_PORT = 32413
private const val GROUP = "239.0.0.250"

internal fun isPlayerSearch(message: String): Boolean =
    message.substringBefore('\n').trimEnd() in listOf("M-SEARCH * HTTP/1.0", "M-SEARCH * HTTP/1.1")

internal fun localServers(uris: List<String>) = uris.mapNotNull { it.toHttpUrlOrNull()?.host }
    .filter(::isPrivateAddress).distinct()

internal suspend fun advertise(
    context: Context,
    identity: CompanionIdentity,
    uris: List<String>,
    routes: (CoroutineScope) -> CompanionRoutes,
) {
    while (currentCoroutineContext().isActive) {
        try {
            val address = lanIpv4(context)?.let { InetAddress.getByName(it) }
            if (address != null && address.isSiteLocalAddress) {
                coroutineScope {
                    val handler = routes(this)
                    val http = LocalHttpServer(route = { request, _ -> handler.handle(request) })
                    try {
                        val port = http.start(address = address)
                        discover(context, address, identity, port, localServers(uris))
                    } finally {
                        coroutineContext.cancelChildren()
                        http.stop()
                    }
                }
            }
        } catch (_: IOException) {
            // The active network may have disappeared while the sockets were open.
        } catch (_: SecurityException) {
            return
        }
        delay(3000)
    }
}

private suspend fun discover(
    context: Context,
    address: InetAddress,
    identity: CompanionIdentity,
    port: Int,
    servers: List<String>,
) {
    val network = NetworkInterface.getByInetAddress(address) ?: return
    val group = InetAddress.getByName(GROUP)
    val targets = servers.map { InetAddress.getByName(it) } + group
    val lock = context.getSystemService(WifiManager::class.java)?.createMulticastLock("Overwatch:Plex")
    MulticastSocket(null).use { socket ->
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(SEARCH_PORT))
        socket.networkInterface = network
        socket.timeToLive = 1
        socket.soTimeout = 500
        socket.joinGroup(InetSocketAddress(group, SEARCH_PORT), network)
        val response = identity.advertisement("HTTP/1.0 200 OK", port)
        val buffer = ByteArray(2048)
        val packet = DatagramPacket(buffer, buffer.size)
        fun announce(verb: String) {
            val data = identity.advertisement("$verb * HTTP/1.0", port)
            for (target in targets) {
                try {
                    socket.send(DatagramPacket(data, data.size, target, ANNOUNCE_PORT))
                } catch (_: IOException) {
                    // Other interfaces on the Plex server may be unreachable from this TV.
                }
            }
        }
        lock?.acquire()
        try {
            var nextHello = 0L
            var checkNetwork = 0L
            while (currentCoroutineContext().isActive) {
                val now = SystemClock.elapsedRealtime()
                if (now >= checkNetwork) {
                    if (lanIpv4(context) != address.hostAddress) break
                    checkNetwork = now + 5000
                }
                if (now >= nextHello) {
                    announce("HELLO")
                    nextHello = now + 30_000
                }
                packet.length = buffer.size
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                if (packet.address.isSiteLocalAddress && isPlayerSearch(String(buffer, 0, packet.length, Charsets.US_ASCII))) {
                    socket.send(DatagramPacket(response, response.size, packet.socketAddress))
                }
            }
        } finally {
            lock?.release()
            announce("BYE")
        }
    }
}
