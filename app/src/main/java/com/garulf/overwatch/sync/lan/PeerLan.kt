package com.garulf.overwatch.sync.lan

import android.content.Context
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.backup.share.shareServiceName
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal data class LanPeer(val id: String, val name: String, val pairingId: String = "")

internal data class LanPairing(val peer: LanPeer, val code: String?, val confirmed: Boolean) {
    override fun toString() = "LanPairing(peer=$peer, confirmed=$confirmed)"
}

internal data class LanState(
    val ownId: String = "",
    val peers: List<LanPeer> = emptyList(),
    val nearby: List<LanPeer> = emptyList(),
    val connected: Set<String> = emptySet(),
    val pairingOpen: Boolean = false,
    val pairing: LanPairing? = null,
    val error: String? = null,
)

internal data class LanMessage(val id: String, val payload: String, val pairingId: String = "") {
    override fun toString() = "LanMessage(id=$id)"
}

private const val PAIR_WINDOW_MS = 180_000L
private const val ATTEMPTS = 5
private const val MAX_PENDING = 6
private const val HANDSHAKE_MS = 10_000
private const val NO_NETWORK = "Connect this TV to your home network."
private const val STORAGE_ERROR = "Couldn't save the paired TVs. Try again."
private val DEVICE_ID = Regex("[a-zA-Z0-9_-]{43}")

private class PairAttempt(val socket: Socket, val id: String) {
    val approved = CompletableDeferred<Unit>()
}

private class Link(val socket: Socket, val peer: LanPeer) {
    val generation = Any()
    val outbox = Channel<ByteArray>(8)
}

private class Delivery(val link: Link, val payload: String)

internal class PeerLan(
    private val platform: LanPlatform,
    private val deviceName: () -> String,
    scope: CoroutineScope,
    private val intervalMs: Long = 5_000L,
    private val windowMs: Long = PAIR_WINDOW_MS,
) {
    constructor(context: Context, deviceName: () -> String, scope: CoroutineScope) :
        this(AndroidLan(context.applicationContext), deviceName, scope)

    private val serial = Dispatchers.IO.limitedParallelism(1)
    private val events = CoroutineScope(scope.coroutineContext + serial)
    private val status = MutableStateFlow(LanState())
    val state: StateFlow<LanState> = status.asStateFlow()
    private val links = ConcurrentHashMap<String, Link>()
    private val inbox = Channel<Delivery>(8)
    val messages: Flow<LanMessage> = inbox.receiveAsFlow().mapNotNull { delivery ->
        val peer = delivery.link.peer
        if (links[peer.id] === delivery.link) LanMessage(peer.id, delivery.payload, peer.pairingId) else null
    }

    private lateinit var identity: LanIdentity
    private var monitor: Job? = null
    private var expiry: Job? = null
    private var attempts = 0
    private var pending: PairAttempt? = null
    private var binding: LanBinding? = null
    private var server: ServerSocket? = null
    private var discovery: Job? = null
    private var found = emptyMap<String, FoundTv>()
    private val sockets = mutableSetOf<Socket>()
    private val dialing = mutableSetOf<String>()

    fun start() {
        events.launch { if (initialize()) monitorNetwork() }
    }

    fun stop() {
        events.launch {
            closeWindow()
            stopMonitor()
        }
    }

    fun openPairing() {
        events.launch {
            if (!initialize() || status.value.pairingOpen) return@launch
            attempts = 0
            status.value = status.value.copy(pairingOpen = true, error = null)
            updateNearby()
            expiry = events.launch {
                delay(windowMs)
                closeWindow("Pairing expired. Start again on both TVs.")
            }
            monitorNetwork()
        }
    }

    fun closePairing() {
        events.launch { closeWindow() }
    }

    fun pair(id: String) {
        events.launch {
            val tv = found[id] ?: return@launch
            if (pending != null || status.value.nearby.none { it.id == id }) return@launch
            dial(id, tv, pairing = true)
        }
    }

    fun confirm(code: String) {
        events.launch {
            val pairing = status.value.pairing ?: return@launch
            if (pairing.code == code && pending?.approved?.complete(Unit) == true) {
                status.value = status.value.copy(pairing = pairing.copy(confirmed = true))
            }
        }
    }

    fun reject() {
        events.launch { cancelAttempt() }
    }

    fun forget(id: String) {
        events.launch {
            val peers = status.value.peers.filterNot { it.id == id }
            if (peers.size == status.value.peers.size) return@launch
            links.remove(id)?.socket?.disconnect()
            if (!persist(peers)) {
                closeWindow(STORAGE_ERROR)
                stopMonitor()
                return@launch
            }
            updateNearby()
            monitorNetwork()
        }
    }

    fun connection(id: String): Any? = links[id]?.generation

    fun send(id: String, payload: String, pairingId: String? = null): Boolean {
        val link = links[id] ?: return false
        if (pairingId != null && pairingId != link.peer.pairingId) return false
        if (payload.length !in 1..MAX_FRAME_BYTES) return false
        val bytes = payload.toByteArray()
        return bytes.size <= MAX_FRAME_BYTES && link.outbox.trySend(bytes).isSuccess
    }

    private fun initialize(): Boolean {
        if (status.value.ownId.isNotEmpty()) return true
        return try {
            identity = platform.identity()
            status.value = LanState(ownId = identity.id, peers = platform.load(identity.id))
            true
        } catch (_: Exception) {
            status.value = LanState(error = "Couldn't read the paired TVs. Try again.")
            false
        }
    }

    private fun persist(peers: List<LanPeer>): Boolean {
        return try {
            platform.save(identity.id, peers)
            status.value = status.value.copy(peers = peers, connected = links.keys.toSet(), error = null)
            true
        } catch (_: Exception) {
            status.value = status.value.copy(error = STORAGE_ERROR)
            false
        }
    }

    private fun closeWindow(error: String? = null) {
        expiry?.cancel()
        expiry = null
        cancelAttempt()
        status.value = status.value.copy(pairingOpen = false, nearby = emptyList(), error = error ?: status.value.error)
        if (status.value.peers.isEmpty()) stopMonitor()
    }

    private fun cancelAttempt() {
        pending?.approved?.cancel()
        pending?.socket?.disconnect()
        pending = null
        status.value = status.value.copy(pairing = null)
    }

    private fun beginAttempt(socket: Socket, peer: LanPeer): Boolean {
        if (!status.value.pairingOpen || pending != null) return false
        if (++attempts > ATTEMPTS) {
            closeWindow("Too many pairing attempts. Start again on both TVs.")
            return false
        }
        pending = PairAttempt(socket, peer.id)
        status.value = status.value.copy(pairing = LanPairing(peer, null, false), error = null)
        return true
    }

    private fun monitorNetwork() {
        if (status.value.peers.isEmpty() && !status.value.pairingOpen) return stopMonitor()
        if (monitor != null) return
        monitor = events.launch {
            try {
                while (isActive) {
                    try {
                        val current = platform.binding()
                        if (binding != current || server?.isClosed != false) {
                            unbind()
                            if (current == null) {
                                status.value = status.value.copy(error = NO_NETWORK)
                            } else {
                                listen(current)
                            }
                        }
                        reconnect()
                    } catch (_: Exception) {
                        unbind()
                        status.value = status.value.copy(error = "Couldn't connect to the home network. Retrying…")
                    }
                    delay(intervalMs)
                }
            } finally {
                if (monitor === coroutineContext[Job]) unbind()
            }
        }
    }

    private fun stopMonitor() {
        monitor?.cancel()
        monitor = null
        unbind()
    }

    private fun unbind() {
        cancelAttempt()
        discovery?.cancel()
        discovery = null
        if (server != null) {
            try {
                platform.advertiser.stop()
            } catch (_: RuntimeException) {
            }
        }
        server?.disconnect()
        server = null
        binding = null
        found = emptyMap()
        links.clear()
        sockets.forEach { it.disconnect() }
        sockets.clear()
        dialing.clear()
        status.value = status.value.copy(nearby = emptyList(), connected = emptySet())
    }

    private fun listen(network: LanBinding) {
        val listener = ServerSocket(0, MAX_PENDING, network.address)
        server = listener
        binding = network
        platform.advertiser.advertise(shareServiceName(deviceName().deviceLabel()), listener.localPort, identity.id)
        status.value = status.value.copy(error = null)
        events.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    val socket = listener.accept()
                    withContext(NonCancellable + serial) {
                        if (server === listener && socket.inetAddress.homeAddress() && sockets.size < MAX_PENDING + links.size) {
                            attach(socket, null, null)
                        } else {
                            socket.disconnect()
                        }
                    }
                }
            } catch (_: Exception) {
                listener.disconnect()
            }
        }
        discovery = events.launch {
            try {
                platform.finder.find(identity.id).collect { devices ->
                    found = devices.filter { it.deviceId?.matches(DEVICE_ID) == true && it.deviceId != identity.id }
                        .associateBy { checkNotNull(it.deviceId) }
                    updateNearby()
                    reconnect()
                }
            } catch (_: Exception) {
                if (isActive) listener.disconnect()
            }
        }
    }

    private fun updateNearby() {
        val nearby = if (status.value.pairingOpen) found.mapNotNull { (id, tv) ->
            if (trusted(id) == null) LanPeer(id, tv.name.deviceLabel()) else null
        } else emptyList()
        status.value = status.value.copy(nearby = nearby)
    }

    private fun reconnect() {
        for (peer in status.value.peers) {
            if (identity.id < peer.id && !links.containsKey(peer.id) && peer.id !in dialing) {
                found[peer.id]?.let { dial(peer.id, it, pairing = false) }
            }
        }
    }

    private fun dial(id: String, tv: FoundTv, pairing: Boolean) {
        if (!dialing.add(id)) return
        val socket = Socket()
        if (pairing && !beginAttempt(socket, LanPeer(id, tv.name.deviceLabel()))) {
            dialing.remove(id)
            socket.disconnect()
            return
        }
        attach(socket, tv, if (pairing) "" else checkNotNull(trusted(id)).pairingId)
    }

    private fun attach(raw: Socket, target: FoundTv?, request: String?) {
        sockets += raw
        val deadline = events.launch {
            delay(HANDSHAKE_MS.toLong())
            raw.disconnect()
        }
        events.launch(Dispatchers.IO) {
            try {
                raw.soTimeout = HANDSHAKE_MS
                raw.tcpNoDelay = true
                if (target != null) {
                    val address = InetAddress.getByName(target.host)
                    check(address.homeAddress())
                    raw.connect(InetSocketAddress(address, target.port), HANDSHAKE_MS)
                }
                val (secure, id) = identity.handshake(raw, target != null) { candidate ->
                    if (target != null) candidate == target.deviceId
                    else status.value.pairingOpen || trusted(candidate) != null
                }
                val wire = LanWire(secure)
                val generation = request?.also { wire.request(it) } ?: wire.readRequest()
                val peer = if (generation.isEmpty()) {
                    pair(raw, id, wire, target != null, deadline)
                } else {
                    checkNotNull(trusted(id)?.takeIf { it.pairingId == generation })
                }
                wire.ready()
                val link = Link(raw, peer)
                withContext(serial) {
                    check(raw in sockets && !raw.isClosed && trusted(id) == peer && !links.containsKey(id))
                    links[id] = link
                    deadline.cancel()
                    status.value = status.value.copy(connected = links.keys.toSet())
                }
                wire.pump(raw, link.outbox) { payload -> inbox.send(Delivery(link, payload)) }
            } catch (_: Exception) {
                // Untrusted, stale and interrupted sockets all end here. No peer-supplied text enters a log.
            } finally {
                raw.disconnect()
                deadline.cancel()
                withContext(NonCancellable + serial) { detach(raw, target?.deviceId) }
            }
        }
    }

    private suspend fun pair(raw: Socket, id: String, wire: LanWire, client: Boolean, deadline: Job): LanPeer {
        withContext(serial) {
            check(raw in sockets && trusted(id) == null)
            if (!client) check(beginAttempt(raw, LanPeer(id, "TV")))
            check(pending?.socket === raw)
        }
        val proof = wire.prove(identity.id, deviceName(), id, client)
        val attempt = withContext(serial) {
            val attempt = checkNotNull(pending)
            check(attempt.socket === raw && attempt.id == id)
            deadline.cancel()
            status.value = status.value.copy(pairing = LanPairing(proof.peer, proof.code, false))
            attempt
        }
        raw.soTimeout = PAIR_WINDOW_MS.toInt()
        wire.confirm(attempt.approved)
        raw.soTimeout = HANDSHAKE_MS
        withContext(serial) {
            check(pending === attempt && attempt.approved.isCompleted && !attempt.approved.isCancelled)
            check(persist(status.value.peers + proof.peer))
            pending = null
            closeWindow()
        }
        return proof.peer
    }

    private fun detach(raw: Socket, dialed: String?) {
        if (!sockets.remove(raw)) return
        if (dialed != null) dialing.remove(dialed)
        if (pending?.socket === raw) {
            cancelAttempt()
            if (status.value.error == null) status.value = status.value.copy(error = "Pairing failed. Try again on both TVs.")
        }
        val old = links.values.firstOrNull { it.socket === raw } ?: return
        links.remove(old.peer.id)
        status.value = status.value.copy(connected = links.keys.toSet())
    }

    private fun trusted(id: String) = status.value.peers.firstOrNull { it.id == id }

    private fun InetAddress.homeAddress() = isSiteLocalAddress || isLinkLocalAddress || isLoopbackAddress

    private fun Closeable.disconnect() {
        try {
            close()
        } catch (_: IOException) {
        }
    }
}
