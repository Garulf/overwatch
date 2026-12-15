package com.garulf.overwatch.sync.lan

import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.TvFinder
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerLanTest {
    private val network = MutableStateFlow<List<FoundTv>>(emptyList())
    private val house = SupervisorJob()
    private val roomA = Room(network)
    private val roomB = Room(network)
    private val a = newTv(roomA, "Bedroom")
    private val b = newTv(roomB, "Living room")
    private val idA = roomA.identity().id
    private val idB = roomB.identity().id

    private fun newTv(room: Room, name: String, duration: Long = 30_000L, job: Job = house) =
        PeerLan(room, { name }, CoroutineScope(job), intervalMs = 50L, windowMs = duration)

    private fun withTvs(test: suspend () -> Unit) = runBlocking {
        try {
            withTimeout(30_000L) { test() }
        } finally {
            house.cancelAndJoin()
        }
    }

    private suspend fun compare(): String {
        a.openPairing()
        b.openPairing()
        a.state.first { state -> state.nearby.any { it.id == idB } }
        a.pair(idB)
        val mine = checkNotNull(a.state.first { it.pairing?.code != null }.pairing)
        val theirs = checkNotNull(b.state.first { it.pairing?.code != null }.pairing)
        assertEquals("Living room", mine.peer.name)
        assertEquals("Bedroom", theirs.peer.name)
        assertEquals(mine.code, theirs.code)
        assertEquals(mine.peer.pairingId, theirs.peer.pairingId)
        assertTrue(mine.code.orEmpty().matches(Regex("[0-9]{6}")))
        return checkNotNull(mine.code)
    }

    private suspend fun link(): String {
        val code = compare()
        a.confirm(code)
        b.confirm(code)
        val peer = a.state.first { idB in it.connected }.peers.single()
        b.state.first { idA in it.connected }
        assertEquals(roomA.saved.single().pairingId, roomB.saved.single().pairingId)
        return peer.pairingId
    }

    @Test
    fun newPairBlocksApplicationTrafficUntilBothScreensApprove() = withTvs {
        val code = compare()
        a.confirm(code)
        a.state.first { it.pairing?.confirmed == true }
        b.confirm("wrong")
        assertFalse(a.send(idB, "settings"))
        assertFalse(b.send(idA, "title"))
        assertTrue(roomA.saved.isEmpty())
        assertTrue(roomB.saved.isEmpty())
        b.reject()
        a.state.first { it.pairing == null }
        b.state.first { it.pairing == null }
        assertTrue(roomA.saved.isEmpty())
        assertTrue(roomB.saved.isEmpty())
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
        a.state.first { it.peers.isEmpty() && it.connected.isEmpty() }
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
        a.openPairing()
        a.state.first { state -> state.nearby.any { it.id == idB } }
        a.pair(idB)
        a.state.first { it.error != null && it.pairing == null }
        assertTrue(a.state.value.connected.isEmpty())
        assertFalse(a.send(idB, "private"))
        assertTrue(other.state.value.peers.isEmpty())
    }

    @Test
    fun pairedTvRefusesOtherConnectionsOutsideItsPairingWindow() = withTvs {
        link()
        val guest = newTv(Room(network), "Guest")
        guest.openPairing()
        guest.state.first { state -> state.nearby.any { it.id == idA } }
        guest.pair(idA)
        guest.state.first { it.error != null && it.pairing == null }
        assertTrue(guest.state.value.peers.isEmpty())
        assertEquals(setOf(idB), a.state.value.connected)
        assertFalse(guest.send(idA, "data"))
    }

    @Test
    fun failedTrustWriteCannotEnableDataExchange() = withTvs {
        roomB.failWrites = true
        val code = compare()
        a.confirm(code)
        b.confirm(code)
        b.state.first { it.error != null && it.pairing == null }
        assertFalse(a.send(idB, "private"))
        assertFalse(b.send(idA, "private"))
        assertTrue(roomB.saved.isEmpty())
    }

    @Test
    fun pairingWindowExpiresAndStopsAdvertising() = withTvs {
        val tv = newTv(roomA, "Bedroom", duration = 500L)
        tv.openPairing()
        tv.state.first { it.pairingOpen }
        network.first { it.isNotEmpty() }
        tv.state.first { !it.pairingOpen }
        network.first { it.isEmpty() }
        assertTrue(roomA.saved.isEmpty())
    }
}

private class Room(
    private val network: MutableStateFlow<List<FoundTv>>,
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

    override val finder = object : TvFinder {
        override fun find(ownId: String) = network.map { list -> list.filterNot { it.deviceId == ownId } }
    }

    override val advertiser = object : ShareAdvertiser {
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
