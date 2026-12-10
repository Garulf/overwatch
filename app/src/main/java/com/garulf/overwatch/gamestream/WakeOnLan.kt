package com.garulf.overwatch.gamestream

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress

private const val MAC_BYTES = 6
private const val MAC_REPEATS = 16
private const val ROUNDS = 3
private const val PORT_DISCARD = 9
private const val PORT_ECHO = 7
private val IPV4_LITERAL = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
private val MAC_PLAIN = Regex("^[0-9a-fA-F]{12}$")
private val MAC_COLONS = Regex("^([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}$")
private val MAC_DASHES = Regex("^([0-9a-fA-F]{2}-){5}[0-9a-fA-F]{2}$")

fun isValidMac(mac: String) = MAC_PLAIN.matches(mac) || MAC_COLONS.matches(mac) || MAC_DASHES.matches(mac)

fun magicPacket(mac: String): ByteArray {
    require(isValidMac(mac)) { "Not a MAC address" }
    val digits = mac.filter { it != ':' && it != '-' }
    val macBytes = ByteArray(MAC_BYTES) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    val header = ByteArray(MAC_BYTES) { 0xFF.toByte() }
    return header + (1..MAC_REPEATS).flatMap { macBytes.asList() }.toByteArray()
}

private fun ipv4Octets(address: String): ByteArray? {
    val groups = IPV4_LITERAL.matchEntire(address)?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
    return if (groups.all { it in 0..255 }) ByteArray(4) { groups[it].toByte() } else null
}

private fun socketAddress(octets: ByteArray, port: Int) = InetSocketAddress(InetAddress.getByAddress(octets), port)

fun wakeTargets(hostAddress: String): List<InetSocketAddress> {
    val global = ByteArray(4) { 0xFF.toByte() }
    val targets = mutableListOf(socketAddress(global, PORT_DISCARD), socketAddress(global, PORT_ECHO))
    val host = ipv4Octets(hostAddress) ?: return targets
    val subnet = host.copyOf().also { it[3] = 0xFF.toByte() }
    targets += socketAddress(subnet, PORT_DISCARD)
    targets += socketAddress(subnet, PORT_ECHO)
    targets += socketAddress(host, PORT_DISCARD)
    return targets
}

fun interface DatagramSender {
    fun send(bytes: ByteArray, target: InetSocketAddress)
}

class UdpDatagramSender : DatagramSender {
    override fun send(bytes: ByteArray, target: InetSocketAddress) {
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.send(DatagramPacket(bytes, bytes.size, target))
        }
    }
}

fun resolveIpv4(name: String): String? = try {
    InetAddress.getAllByName(name).filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress
} catch (_: IOException) {
    null
}

class WakeOnLan(
    private val sender: DatagramSender,
    private val roundDelayMs: Long = 100,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val resolve: (String) -> String? = ::resolveIpv4,
) {
    suspend fun send(mac: String, hostAddress: String) {
        val packet = magicPacket(mac)
        withContext(io) {
            val literal = if (ipv4Octets(hostAddress) != null) hostAddress else resolve(hostAddress) ?: hostAddress
            val targets = wakeTargets(literal)
            repeat(ROUNDS) { round ->
                if (round > 0) delay(roundDelayMs)
                targets.forEach { target -> sendQuietly(packet, target) }
            }
        }
    }

    private fun sendQuietly(packet: ByteArray, target: InetSocketAddress) {
        try {
            sender.send(packet, target)
        } catch (_: IOException) {
        }
    }
}
