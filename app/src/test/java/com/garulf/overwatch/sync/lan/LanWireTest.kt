package com.garulf.overwatch.sync.lan

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.bouncycastle.crypto.CryptoException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LanWireTest {
    private fun exchange(joinCode: String = "0007", hostId: String = "a", client: Boolean = true) = runBlocking {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
            val outgoing = Socket(listener.inetAddress, listener.localPort)
            val incoming = listener.accept()
            val host = async(Dispatchers.IO) {
                runCatching {
                    incoming.use {
                        it.soTimeout = 5_000
                        LanWire(it).prove("a", "Den", "b", false, "0007")
                    }
                }
            }
            val join = runCatching {
                outgoing.use {
                    it.soTimeout = 5_000
                    LanWire(it).prove("b", "Café", hostId, client, joinCode)
                }
            }
            host.await() to join
        }
    }

    @Test
    fun matchingCodesYieldFreshSharedPairingIds() {
        val (host, join) = exchange()
        val pairing = host.getOrThrow().pairingId
        assertEquals(LanPeer("b", "Café", pairing), host.getOrThrow())
        assertEquals(LanPeer("a", "Den", pairing), join.getOrThrow())
        assertTrue(pairing.matches(Regex("[a-zA-Z0-9_-]{43}")))
        assertNotEquals(pairing, exchange().first.getOrThrow().pairingId)
    }

    @Test
    fun bothPeersRejectDifferentCodesAtKeyConfirmation() {
        val (host, join) = exchange(joinCode = "7000")
        assertTrue(host.exceptionOrNull() is CryptoException)
        assertTrue(join.exceptionOrNull() is CryptoException)
    }

    @Test
    fun sameCodeWithDifferentTlsIdentitiesOrRolesCannotPair() {
        for ((host, join) in listOf(exchange(hostId = "c"), exchange(client = false))) {
            assertTrue(host.isFailure)
            assertTrue(join.isFailure)
        }
    }

    @Test
    fun rejectsInvalidCodesBeforeSendingAndRejectsLegacyPairing() {
        val sent = ByteArrayOutputStream()
        val wire = LanWire(object : Socket() {
            override fun getInputStream() = byteArrayOf(3, 68, 101, 110).inputStream()
            override fun getOutputStream() = sent
        })
        for (code in listOf("123", "12345", "12 4", "１２３４")) {
            assertThrows(IllegalArgumentException::class.java) { wire.prove("a", "Den", "b", true, code) }
        }
        assertEquals(0, sent.size())
        assertThrows(IllegalStateException::class.java) { wire.prove("a", "Den", "b", true, "0007") }
        assertTrue(sent.toByteArray().first().toInt() and 0xff > 192)
    }
}
