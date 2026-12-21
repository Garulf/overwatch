package com.garulf.overwatch.web

import com.garulf.overwatch.sync.Agreement
import com.garulf.overwatch.sync.PairingUi
import com.garulf.overwatch.sync.Plan
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.sync.lan.LanState
import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test

class LinkedTvsTest {
    private val peer = LanPeer("peer", "Den", "pair")
    private val lan = LanState(peers = listOf(peer), connected = setOf(peer.id))
    private val address = PhoneAccessAddress("192.168.1.4", 8759)
    private val link = Agreement("pair", Plan(links = mapOf("here" to "there")), initial = false)
    private val pairing = PairingUi(
        links = mapOf(peer.id to link),
        live = setOf(peer.id),
        phoneAddresses = mapOf(peer.id to address),
    )

    @Test fun onlyAcceptsPhonePortsAtTheConnectedHomeAddress() {
        val host = InetAddress.getByName(address.ip)
        assertEquals(address, phoneAddress(host, "8759"))
        for (payload in listOf("", "80", "8753", "8760", "8754/path", "http://192.168.1.5:8754")) {
            assertNull(phoneAddress(host, payload))
        }
        assertNull(phoneAddress(null, "8754"))
        assertNull(phoneAddress(InetAddress.getByName("127.0.0.1"), "8754"))
        assertNull(phoneAddress(InetAddress.getByName("203.0.113.2"), "8754"))
    }

    @Test fun onlyListsCurrentCompletedLinks() {
        assertEquals(listOf(LinkedTv("Den", address)), linkedTvs(pairing, lan, true))
        assertTrue(linkedTvs(pairing.copy(links = emptyMap()), lan, true).isEmpty())
        for (invalid in listOf(link.copy(initial = true), link.copy(pairing = "old"))) {
            assertTrue(linkedTvs(pairing.copy(links = mapOf(peer.id to invalid)), lan, true).isEmpty())
        }
    }

    @Test fun disablesTargetsWhenSyncOrPhoneAccessIsUnavailable() {
        val disabled = listOf(LinkedTv("Den", null))
        assertEquals(disabled, linkedTvs(pairing, lan, false))
        assertEquals(disabled, linkedTvs(pairing, lan.copy(connected = emptySet()), true))
        assertEquals(disabled, linkedTvs(pairing.copy(live = emptySet()), lan, true))
        assertEquals(disabled, linkedTvs(pairing.copy(phoneAddresses = emptyMap()), lan, true))
    }
}
