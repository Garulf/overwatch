package com.garulf.overwatch.sync.lan

import android.content.Context
import android.os.SystemClock
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.backup.share.shareServiceName
import com.garulf.overwatch.sync.SetupScope
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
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

internal data class SetupOffer(val peer: LanPeer, val scope: SetupScope, val expiresAtMs: Long) {
    fun availableTo(remote: LanPeer, now: Long) = peer == remote && now < expiresAtMs && (scope.profiles || scope.settings)
}

internal data class LanState(
    val ownId: String = "",
    val peers: List<LanPeer> = emptyList(),
    val nearby: List<LanPeer> = emptyList(),
    val connected: Set<String> = emptySet(),
    val pairingOpen: Boolean = false,
    val hostCode: String? = null,
    val expiresAtMs: Long = 0L,
    val connecting: Boolean = false,
    val sharing: SetupScope = SetupScope(),
    val offer: SetupOffer? = null,
    val error: String? = null,
) {
    val joining get() = pairingOpen && hostCode == null
    override fun toString() = "LanState(peers=${peers.size}, pairingOpen=$pairingOpen, connecting=$connecting)"
}

internal data class LanMessage(val id: String, val payload: String, val pairingId: String = "") {
    override fun toString() = "LanMessage(id=$id)"
}

internal const val PAIR_WINDOW_MS = 180_000L
private const val SETUP_WINDOW_MS = 300_000L
private const val ATTEMPTS = 5
private const val MAX_PENDING = 6
private const val HANDSHAKE_MS = 10_000
private const val NO_NETWORK = "Connect this TV to your home network."
private const val STORAGE_ERROR = "Couldn't save the paired TVs. Try again."
private val DEVICE_ID = Regex("[a-zA-Z0-9_-]{43}")

private class PairAttempt(val socket: Socket, val id: String, val code: String)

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
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    constructor(context: Context, deviceName: () -> String, scope: CoroutineScope) :
        this(AndroidLan(context.applicationContext), deviceName, scope, now = SystemClock::elapsedRealtime)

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

    fun openPairing() = openWindow(host = true)

    fun joinPairing() = openWindow(host = false)

    private fun openWindow(host: Boolean) {
        events.launch {
            if (!initialize() || status.value.pairingOpen) return@launch
            attempts = 0
            val code = if (host) SecureRandom().nextInt(10_000).toString().padStart(4, '0') else null
            status.value = status.value.copy(
                pairingOpen = true, hostCode = code, expiresAtMs = now() + windowMs,
                sharing = SetupScope(), offer = null, error = null,
            )
            expiry = events.launch {
                delay(windowMs)
                closeWindow(if (host) "Code expired. Choose Pair another TV for a new code." else "Pairing timed out. Try again.")
            }
            monitorNetwork()
            server?.let { listener ->
                if (host) advertiseCode(listener) else discover(listener)
            }
        }
    }

    fun setSharing(scope: SetupScope) {
        events.launch {
            if (status.value.hostCode != null && pending == null) status.value = status.value.copy(sharing = scope)
        }
    }

    fun finishSetup(offer: SetupOffer) {
        events.launch {
            if (status.value.offer === offer) status.value = status.value.copy(offer = null)
        }
    }

    fun closePairing() {
        events.launch {
            status.value = status.value.copy(offer = null)
            closeWindow()
        }
    }

    fun pair(id: String, code: String) {
        events.launch {
            if (!status.value.joining) return@launch
            val tv = found[id] ?: return@launch
            if (code.length != 4 || !code.all { it in '0'..'9' } || trusted(id) != null) return@launch
            dial(id, tv, code)
        }
    }

    fun forget(id: String) {
        events.launch {
            val peers = status.value.peers.filterNot { it.id == id }
            if (peers.size == status.value.peers.size) return@launch
            links.remove(id)?.socket?.disconnect()
            if (status.value.offer?.peer?.id == id) status.value = status.value.copy(offer = null)
            if (!persist(peers)) {
                closeWindow(STORAGE_ERROR)
                stopMonitor()
                return@launch
            }
            updateNearby()
            monitorNetwork()
        }
    }

    fun address(id: String, connection: Any): InetAddress? =
        links[id]?.takeIf { it.generation === connection }?.socket?.inetAddress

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
        val joining = status.value.joining
        stopAdvertisingCode()
        status.value = status.value.copy(
            pairingOpen = false, hostCode = null, expiresAtMs = 0L, nearby = emptyList(),
            error = error ?: status.value.error,
        )
        if (status.value.peers.isEmpty()) {
            stopMonitor()
        } else if (joining) {
            server?.let(::discover)
        }
    }

    private fun cancelAttempt() {
        pending?.socket?.disconnect()
        pending = null
        status.value = status.value.copy(connecting = false)
    }

    private fun beginAttempt(socket: Socket, id: String, code: String): Boolean {
        val current = status.value
        if (!current.pairingOpen || now() >= current.expiresAtMs || pending != null || attempts >= ATTEMPTS) return false
        attempts++
        pending = PairAttempt(socket, id, code)
        status.value = current.copy(connecting = true, error = null)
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
        stopAdvertisingCode()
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
        status.value = status.value.copy(nearby = emptyList(), connected = emptySet(), offer = null)
    }

    private fun listen(network: LanBinding) {
        val listener = ServerSocket(0, MAX_PENDING, network.address)
        server = listener
        binding = network
        platform.advertiser.advertise(shareServiceName(deviceName().deviceLabel()), listener.localPort, identity.id)
        if (status.value.hostCode != null) advertiseCode(listener)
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
        discover(listener)
    }

    private fun discover(listener: ServerSocket) {
        discovery?.cancel()
        found = emptyMap()
        val joining = status.value.joining
        val finder = if (joining) platform.pairingFinder else platform.finder
        discovery = events.launch {
            try {
                finder.find(identity.id).collect { devices ->
                    found = devices.filter { it.deviceId?.matches(DEVICE_ID) == true && it.deviceId != identity.id }
                        .associateBy { checkNotNull(it.deviceId) }
                    if (joining) updateNearby() else reconnect()
                }
            } catch (_: Exception) {
                if (isActive) listener.disconnect()
            }
        }
    }

    private fun advertiseCode(listener: ServerSocket) {
        platform.pairingAdvertiser.advertise(shareServiceName(deviceName().deviceLabel()), listener.localPort, identity.id)
    }

    private fun stopAdvertisingCode() {
        if (server != null && status.value.hostCode != null) {
            try {
                platform.pairingAdvertiser.stop()
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun updateNearby() {
        if (!status.value.joining) return
        val nearby = found.mapNotNull { (id, tv) ->
            if (trusted(id) == null) LanPeer(id, tv.name.deviceLabel()) else null
        }
        status.value = status.value.copy(nearby = nearby)
    }

    private fun reconnect() {
        if (status.value.joining) return
        for (peer in status.value.peers) {
            if (identity.id < peer.id && !links.containsKey(peer.id) && peer.id !in dialing) {
                found[peer.id]?.let { dial(peer.id, it) }
            }
        }
    }

    private fun dial(id: String, tv: FoundTv, code: String? = null) {
        if (!dialing.add(id)) return
        val socket = Socket()
        if (code != null && !beginAttempt(socket, id, code)) {
            dialing.remove(id)
            socket.disconnect()
            return
        }
        attach(socket, tv, if (code != null) "" else checkNotNull(trusted(id)).pairingId)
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
                    else status.value.hostCode != null || trusted(candidate) != null
                }
                val wire = LanWire(secure)
                val generation = request?.also { wire.request(it) } ?: wire.readRequest()
                val peer = if (generation.isEmpty()) {
                    pair(raw, id, wire, target != null)
                } else {
                    checkNotNull(trusted(id)?.takeIf { it.pairingId == generation })
                }
                if (generation.isNotEmpty()) wire.ready()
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

    private suspend fun pair(raw: Socket, id: String, wire: LanWire, client: Boolean): LanPeer {
        val attempt = withContext(serial) {
            check(raw in sockets && trusted(id) == null)
            if (!client) check(beginAttempt(raw, id, checkNotNull(status.value.hostCode)))
            checkNotNull(pending).also { check(it.socket === raw && it.id == id) }
        }
        val peer = wire.prove(identity.id, deviceName(), id, client, attempt.code)
        withContext(serial) {
            check(pending === attempt && !raw.isClosed && now() < status.value.expiresAtMs)
            check(persist(status.value.peers + peer))
            if (!client) {
                val offer = SetupOffer(peer, status.value.sharing, now() + SETUP_WINDOW_MS)
                status.value = status.value.copy(offer = offer)
            }
            pending = null
            closeWindow()
        }
        try {
            wire.ready()
        } catch (failure: Exception) {
            withContext(NonCancellable + serial) {
                if (status.value.offer?.peer == peer) status.value = status.value.copy(offer = null)
                if (trusted(id) == peer && id !in status.value.connected && persist(status.value.peers - peer)) {
                    status.value = status.value.copy(error = "Couldn't finish pairing. Try again.")
                    monitorNetwork()
                }
            }
            throw failure
        }
        return peer
    }

    private fun detach(raw: Socket, dialed: String?) {
        if (!sockets.remove(raw)) return
        if (dialed != null) dialing.remove(dialed)
        if (pending?.socket === raw) {
            cancelAttempt()
            if (attempts >= ATTEMPTS) {
                closeWindow("Too many attempts. Start pairing again.")
            } else if (status.value.error == null) {
                status.value = status.value.copy(error = "Couldn't pair. Check the code and try again.")
            }
        }
        val old = links.values.firstOrNull { it.socket === raw } ?: return
        links.remove(old.peer.id)
        val offer = status.value.offer?.takeUnless { it.peer == old.peer }
        status.value = status.value.copy(connected = links.keys.toSet(), offer = offer)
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
