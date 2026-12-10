package com.garulf.overwatch.gamestream

import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class WakeOnLanTest {
    private val mac = "00:11:22:33:44:55"
    private val macBytes = byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55)

    private class RecordingSender : DatagramSender {
        val sent = mutableListOf<Pair<ByteArray, InetSocketAddress>>()
        val threads = mutableListOf<String>()

        override fun send(bytes: ByteArray, target: InetSocketAddress) {
            sent += bytes to target
            threads += Thread.currentThread().name
        }
    }

    private fun List<InetSocketAddress>.pairs() = map { it.address.hostAddress to it.port }

    private val hostNameTargets = listOf("255.255.255.255" to 9, "255.255.255.255" to 7)

    private val albedoTargets = listOf(
        "255.255.255.255" to 9,
        "255.255.255.255" to 7,
        "10.0.0.255" to 9,
        "10.0.0.255" to 7,
        "10.0.0.80" to 9,
    )

    @Test
    fun packetIs102Bytes() {
        assertEquals(102, magicPacket(mac).size)
    }

    @Test
    fun packetBytes() {
        val expected = ByteArray(6) { 0xFF.toByte() } + (1..16).flatMap { macBytes.toList() }.toByteArray()
        assertArrayEquals(expected, magicPacket(mac))
    }

    @Test
    fun macSeparatorsAccepted() {
        val expected = magicPacket(mac)
        assertArrayEquals(expected, magicPacket("00-11-22-33-44-55"))
        assertArrayEquals(expected, magicPacket("001122334455"))
    }

    @Test
    fun badMacThrows() {
        listOf("", "00:11:22:33:44", "00:11:22:33:44:5G", "00:11-22:33:44:55", "0011.2233.4455", "00:11:22:33:44:55:66")
            .forEach { bad -> assertThrows(bad, IllegalArgumentException::class.java) { magicPacket(bad) } }
    }

    @Test
    fun wakeTargetsForHost() {
        assertEquals(albedoTargets, wakeTargets("10.0.0.80").pairs())
    }

    @Test
    fun wakeTargetsForHostName() {
        assertEquals(hostNameTargets, wakeTargets("albedo.lan").pairs())
        assertFalse(wakeTargets("albedo.lan").any { it.isUnresolved })
    }

    @Test
    fun wakeTargetsForOutOfRangeLiteralAreGlobalOnly() {
        assertEquals(hostNameTargets, wakeTargets("10.0.0.300").pairs())
    }

    @Test
    fun sendsThreeRounds() = runTest {
        val sender = RecordingSender()
        WakeOnLan(sender, roundDelayMs = 100, io = StandardTestDispatcher(testScheduler)).send(mac, "10.0.0.80")
        assertEquals(15, sender.sent.size)
        assertEquals(albedoTargets * 3, sender.sent.map { it.second.address.hostAddress to it.second.port })
        assertEquals(200L, testScheduler.currentTime)
        sender.sent.forEach { assertArrayEquals(magicPacket(mac), it.first) }
    }

    @Test
    fun hostNameResolvesThenSendsToAllTargets() = runTest {
        val sender = RecordingSender()
        val asked = mutableListOf<String>()
        val wol = WakeOnLan(sender, 0, StandardTestDispatcher(testScheduler)) { asked += it; "10.0.0.80" }
        wol.send(mac, "albedo.lan")
        assertEquals(listOf("albedo.lan"), asked)
        assertEquals(albedoTargets, sender.sent.take(5).map { it.second.address.hostAddress to it.second.port })
    }

    @Test
    fun hostNameUnresolvedUsesGlobalBroadcastOnly() = runTest {
        val sender = RecordingSender()
        WakeOnLan(sender, 0, StandardTestDispatcher(testScheduler)) { null }.send(mac, "albedo.lan")
        assertEquals(6, sender.sent.size)
        assertEquals(hostNameTargets * 3, sender.sent.map { it.second.address.hostAddress to it.second.port })
    }

    @Test
    fun literalAddressIsNotResolved() = runTest {
        val wol = WakeOnLan(RecordingSender(), 0, StandardTestDispatcher(testScheduler)) { error("must not resolve") }
        wol.send(mac, "10.0.0.80")
    }

    @Test
    fun sendRunsOnIoDispatcher() = runTest {
        val executor = Executors.newSingleThreadExecutor { Thread(it, "wol-io") }
        val resolvedOn = mutableListOf<String>()
        try {
            val sender = RecordingSender()
            val wol = WakeOnLan(sender, 0, executor.asCoroutineDispatcher()) {
                resolvedOn += Thread.currentThread().name
                "10.0.0.80"
            }
            wol.send(mac, "albedo.lan")
            assertEquals(setOf("wol-io"), sender.threads.toSet())
            assertEquals(listOf("wol-io"), resolvedOn)
        } finally {
            executor.shutdownNow()
        }
    }

    private operator fun <T> List<T>.times(n: Int): List<T> = (1..n).flatMap { this }
}
