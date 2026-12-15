package com.garulf.overwatch.sync.lan

import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.TvFinder
import com.garulf.overwatch.sync.SetupScope
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerLanTest {
    private val network = Network()
    private val house = SupervisorJob()
    private val roomA = Room(network)
    private val roomB = Room(network)
    private val a = newTv(roomA, "Bedroom")
    private val b = newTv(roomB, "Living room")
    private val idA = roomA.identity().id
    private val idB = roomB.identity().id

    private fun newTv(room: Room, name: String, duration: Long = 60_000L) =
        PeerLan(room, { name }, CoroutineScope(house), intervalMs = 50L, windowMs = duration)

    private fun withTvs(test: suspend () -> Unit) = runBlocking {
        try {
            withTimeout(60_000L) { test() }
        } finally {
            house.cancelAndJoin()
        }
    }

    private suspend fun startPairing(): String {
        a.openPairing()
        val code = checkNotNull(a.state.first { it.hostCode != null }.hostCode)
        join(b, idA)
        return code
    }

    private suspend fun join(tv: PeerLan, host: String) {
        tv.joinPairing()
        tv.state.first { state -> state.nearby.any { it.id == host } }
    }

    private suspend fun link() = connect(startPairing())

    private suspend fun connect(code: String): String {
        b.pair(idA, code)
        val host = a.state.first { idB in it.connected }
        val joiner = b.state.first { idA in it.connected }
        assertFalse(host.pairingOpen)
        assertFalse(joiner.pairingOpen)
        assertNull(host.hostCode)
        assertTrue(joiner.nearby.isEmpty())
        val generation = host.peers.single().pairingId
        assertEquals(LanPeer(idB, "Living room", generation), roomA.saved.single())
        assertEquals(LanPeer(idA, "Bedroom", generation), roomB.saved.single())
        return generation
    }

    private fun wrong(code: String) = if (code == "0000") "0001" else "0000"

    @Test
    fun hostShowsFourDigitsBeforeDiscoveryAndOnlyTheJoinerEntersThem() = withTvs {
        val code = startPairing()
        assertTrue(code.matches(Regex("[0-9]{4}")))
        assertFalse(a.state.value.toString().contains(code))
        assertNull(b.state.value.hostCode)
        assertEquals(listOf(LanPeer(idA, "Bedroom")), b.state.value.nearby)
        assertEquals("Overwatch Bedroom", network.pairing.value.single().serviceName)
        assertTrue(a.state.value.nearby.isEmpty())
        connect(code)
        assertTrue(network.pairing.value.isEmpty())
    }

    @Test
    fun wrongCodeBlocksApplicationTrafficAndCanBeRetried() = withTvs {
        val code = startPairing()
        b.pair(idA, wrong(code))
        b.state.first { it.error != null && !it.connecting }
        val host = a.state.first { it.error != null && !it.connecting }
        assertEquals(code, host.hostCode)
        assertNull(host.offer)
        assertFalse(a.send(idB, "settings"))
        assertFalse(b.send(idA, "title"))
        assertTrue(roomA.saved.isEmpty())
        assertTrue(roomB.saved.isEmpty())
        connect(code)
    }

    @Test
    fun fifthWrongCodeClosesHostWindowEvenAcrossDifferentJoiners() = withTvs {
        a.openPairing()
        val code = checkNotNull(a.state.first { it.hostCode != null }.hostCode)
        repeat(5) { index ->
            val tv = newTv(Room(network), "Guest $index")
            join(tv, idA)
            tv.pair(idA, wrong(code))
            tv.state.first { it.error != null && !it.connecting }
            if (index < 4) {
                val host = a.state.first { it.error != null && !it.connecting }
                assertEquals(code, host.hostCode)
            }
        }
        val locked = a.state.first { !it.pairingOpen }
        assertNull(locked.hostCode)
        assertTrue(locked.error.orEmpty().contains("Too many attempts"))
        assertTrue(network.pairing.value.isEmpty())
        assertTrue(roomA.saved.isEmpty())
    }

    @Test
    fun onlyHostOffersItsSelectedSetupScopeAndCanClearIt() = withTvs {
        val code = startPairing()
        val scope = SetupScope(profiles = false)
        a.setSharing(scope)
        a.state.first { it.sharing == scope }
        b.setSharing(SetupScope(settings = false))
        connect(code)
        val offer = checkNotNull(a.state.value.offer)
        assertEquals(roomA.saved.single(), offer.peer)
        assertEquals(scope, offer.scope)
        val beforeExpiry = offer.expiresAtMs - 1
        assertTrue(offer.availableTo(offer.peer, beforeExpiry))
        assertFalse(offer.availableTo(offer.peer, offer.expiresAtMs))
        assertFalse(offer.availableTo(offer.peer.copy(pairingId = "old"), beforeExpiry))
        val empty = offer.copy(scope = SetupScope(profiles = false, settings = false))
        assertFalse(empty.availableTo(offer.peer, beforeExpiry))
        assertNull(b.state.value.offer)
        assertEquals(SetupScope(), b.state.value.sharing)
        a.finishSetup(offer)
        a.state.first { it.offer == null }
        assertTrue(a.send(idB, "still paired"))
    }

    @Test
    fun disconnectClearsUnusedSetupOffer() = withTvs {
        link()
        checkNotNull(a.state.value.offer)
        b.stop()
        val host = a.state.first { it.connected.isEmpty() }
        assertNull(host.offer)
    }

    @Test
    fun supportsLargeBidirectionalMessagesAndRejectsOldPairGenerations() = withTvs {
        val generation = link()
        val full = "🍎".repeat(262_144)
        assertTrue(a.send(idB, full, generation))
        assertEquals(LanMessage(idA, full, generation), b.messages.first())
        assertTrue(b.send(idA, "ok"))
        assertEquals(LanMessage(idB, "ok", generation), a.messages.first())
        assertFalse(b.send(idA, full + full + "x"))
        a.forget(idB)
        val forgotten = a.state.first { it.peers.isEmpty() && it.connected.isEmpty() }
        assertNull(forgotten.offer)
        b.state.first { it.connected.isEmpty() }
        assertTrue(roomA.saved.isEmpty())
        assertFalse(b.send(idA, "old offer"))
        b.forget(idA)
        b.state.first { it.peers.isEmpty() }
        val next = link()
        assertNotEquals(generation, next)
        assertFalse(a.send(idB, "stale", generation))
        assertTrue(a.send(idB, "fresh", next))
        assertEquals("fresh", b.messages.first().payload)
    }

    @Test
    fun savedTrustReconnectsAfterRestartsAndNetworkChanges() = withTvs {
        val generation = link()
        a.stop()
        b.stop()
        a.state.first { it.connected.isEmpty() }
        b.state.first { it.connected.isEmpty() }
        val nextA = newTv(roomA, "Bedroom")
        val nextB = newTv(roomB, "Living room")
        nextA.start()
        nextB.start()
        nextA.state.first { idB in it.connected && !it.pairingOpen }
        nextB.state.first { idA in it.connected && !it.pairingOpen }
        roomA.address = null
        nextA.state.first { it.connected.isEmpty() }
        nextB.state.first { it.connected.isEmpty() }
        roomA.address = LanBinding(2L, InetAddress.getLoopbackAddress())
        nextA.state.first { idB in it.connected }
        nextB.state.first { idA in it.connected }
        assertTrue(nextB.send(idA, "reconnected", generation))
        assertEquals("reconnected", nextA.messages.first().payload)
    }

    @Test
    fun forgedDiscoveryIdCannotReplaceThePinnedKey() = withTvs {
        val impostor = Room(network, claimedId = idB)
        val other = newTv(impostor, "Living room")
        other.openPairing()
        val code = checkNotNull(other.state.first { it.hostCode != null }.hostCode)
        join(a, idB)
        a.pair(idB, code)
        a.state.first { it.error != null && !it.connecting }
        assertTrue(a.state.value.connected.isEmpty())
        assertFalse(a.send(idB, "private"))
        assertTrue(other.state.value.peers.isEmpty())
    }

    @Test
    fun pairedTvRefusesOtherConnectionsOutsideItsPairingWindow() = withTvs {
        val code = startPairing()
        connect(code)
        val regular = network.sync.first { list -> list.any { it.deviceId == idA } }
        network.pairing.value = listOf(regular.single { it.deviceId == idA })
        val guest = newTv(Room(network), "Guest")
        join(guest, idA)
        guest.pair(idA, code)
        guest.state.first { it.error != null && !it.connecting }
        assertTrue(guest.state.value.peers.isEmpty())
        assertEquals(setOf(idB), a.state.value.connected)
        assertFalse(guest.send(idA, "data"))
    }

    @Test
    fun forgedPairingAdvertisementCannotTurnAJoinerIntoAHost() = withTvs {
        a.joinPairing()
        val regular = network.sync.first { it.isNotEmpty() }
        assertTrue(network.pairing.value.isEmpty())
        network.pairing.value = regular
        join(b, idA)
        b.pair(idA, "1234")
        b.state.first { it.error != null && !it.connecting }
        assertTrue(a.state.value.pairingOpen)
        assertNull(a.state.value.hostCode)
        assertTrue(roomA.saved.isEmpty())
        assertTrue(roomB.saved.isEmpty())
    }

    @Test
    fun failedTrustWriteCannotEnableDataExchange() = withTvs {
        roomB.failWrites = true
        val code = startPairing()
        b.pair(idA, code)
        b.state.first { it.error != null && !it.connecting }
        val host = a.state.first { it.error != null && !it.connecting }
        assertNull(host.offer)
        assertTrue(roomA.saved.isEmpty())
        assertFalse(a.send(idB, "private"))
        assertFalse(b.send(idA, "private"))
        assertTrue(roomB.saved.isEmpty())
    }

    @Test
    fun cancellingHostRemovesCodeAndDisappearsFromNearbyTvs() = withTvs {
        startPairing()
        a.closePairing()
        val closed = a.state.first { !it.pairingOpen }
        assertNull(closed.hostCode)
        assertEquals(0L, closed.expiresAtMs)
        assertNull(closed.error)
        b.state.first { it.nearby.isEmpty() }
        assertTrue(network.pairing.value.isEmpty())
        assertTrue(roomA.saved.isEmpty())
    }

    @Test
    fun pairingWindowExpiresAndStopsAdvertising() = withTvs {
        val tv = newTv(roomA, "Bedroom", duration = 1_000L)
        tv.openPairing()
        tv.state.first { it.hostCode != null }
        network.pairing.first { it.isNotEmpty() }
        val expired = tv.state.first { !it.pairingOpen }
        assertNull(expired.hostCode)
        assertTrue(expired.error.orEmpty().contains("expired"))
        network.pairing.first { it.isEmpty() }
        network.sync.first { it.isEmpty() }
        assertTrue(roomA.saved.isEmpty())
    }
}

private class Network {
    val sync = MutableStateFlow<List<FoundTv>>(emptyList())
    val pairing = MutableStateFlow<List<FoundTv>>(emptyList())
}

private class Room(
    network: Network,
    private val claimedId: String? = null,
) : LanPlatform {
    private val identity = HeldCertificate.Builder().build().let { LanIdentity(it.certificate, it.keyPair.private) }

    @Volatile var saved = emptyList<LanPeer>()
    @Volatile var failWrites = false
    @Volatile var address: LanBinding? = LanBinding(1, InetAddress.getLoopbackAddress())
    override fun identity() = identity
    override fun binding() = address

    override fun load(id: String) = saved

    override fun save(id: String, peers: List<LanPeer>) {
        check(!failWrites)
        saved = peers
    }

    override val finder = fakeFinder(network.sync)
    override val pairingFinder = fakeFinder(network.pairing)
    override val advertiser = fakeAdvertiser(network.sync)
    override val pairingAdvertiser = fakeAdvertiser(network.pairing)

    private fun fakeFinder(network: MutableStateFlow<List<FoundTv>>) = object : TvFinder {
        override fun find(ownId: String) = network.map { list -> list.filterNot { it.deviceId == ownId } }
    }

    private fun fakeAdvertiser(network: MutableStateFlow<List<FoundTv>>) = object : ShareAdvertiser {
        private val id get() = claimedId ?: identity.id
        override fun advertise(name: String, port: Int, deviceId: String) {
            val host = checkNotNull(address?.address?.hostAddress)
            val found = FoundTv(name, name.removePrefix("Overwatch "), host, port, id)
            network.update { it + found }
        }

        override fun stop() {
            network.update { list -> list.filterNot { it.deviceId == id } }
        }
    }
}
