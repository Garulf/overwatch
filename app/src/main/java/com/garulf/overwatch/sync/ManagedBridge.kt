package com.garulf.overwatch.sync

import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.cameras.CameraGrant
import com.garulf.overwatch.profile.ManagedPickerClient
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.ManagedRemote
import com.garulf.overwatch.remote.PersonalEdit
import com.garulf.overwatch.sync.data.SyncData
import com.garulf.overwatch.sync.data.SyncPage
import com.garulf.overwatch.sync.media.MediaHandoff
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

@Serializable
internal class Routed(val peer: String, val kind: Kind, val raw: String, val route: String)

internal const val MAIN_USER = "main"

@Serializable
internal class ManagedPoll(
    val ready: Boolean,
    val outgoing: List<Routed>,
    val buttons: PersonalEdit? = null,
    val personal: String? = null,
    val rejectedCameraToken: String? = null,
)

@Serializable
internal data class ManagedView(
    val enabled: Boolean = false,
    val authorized: Set<String> = emptySet(),
    val rooms: Map<String, List<String>> = emptyMap(),
    val peers: Map<String, String> = emptyMap(),
    val playback: Map<String, String> = emptyMap(),
    val routes: Map<String, String> = emptyMap(),
    val incoming: List<Routed> = emptyList(),
    val buttons: ManagedRemote? = null,
    val held: String? = null,
    val house: String? = null,
    val mainSettings: Boolean = false,
    val plexPlayer: Boolean? = null,
    val cameras: CameraGrant? = null,
) {
    fun accepts(message: Routed): Boolean =
        message.raw.length <= BINDER_LIMIT && message.peer in peers &&
            message.route.isNotBlank() && routes[message.peer] == message.route &&
            (message.kind == Kind.PERSONAL || message.kind == Kind.MEDIA && message.peer in playback)
}

private const val BRIDGE_TTL = 4_000L
internal const val BINDER_LIMIT = 180_000
private const val RETRY_MS = 4 * HEARTBEAT_MS

// Binder transactions fail past about 1 MB in total, so the parts that can wait move to a later poll.
internal fun <T> firstFitting(choices: List<T>, limit: Int = BINDER_LIMIT, encode: (T) -> String): Pair<T, String> {
    for (choice in choices) {
        val text = encode(choice)
        if (text.length <= limit) return choice to text
    }
    val last = choices.last()
    return last to encode(last)
}

internal fun ManagedView.fitted(limit: Int = BINDER_LIMIT): Pair<ManagedView, String> = firstFitting(
    listOf(this, copy(house = null), copy(held = null), copy(held = null, house = null)), limit,
) { Json.encodeToString(it) }

internal fun ManagedPoll.fitted(limit: Int = BINDER_LIMIT): Pair<ManagedPoll, String> = firstFitting(
    listOf(this, ManagedPoll(ready, outgoing, buttons, null, rejectedCameraToken)), limit,
) { Json.encodeToString(it) }

internal fun pairingChanged(previous: String?, route: String) =
    previous != null && previous.substringBefore('/') != route.substringBefore('/')

internal class ManagedBridge(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private var viewer: String? = null
    private var last = 0L
    private var view = ManagedView()
    private val queue = ArrayDeque<Routed>()
    private val parked = mutableMapOf<Pair<String, String>, Routed>()

    @Synchronized fun current() = viewer.takeIf { clock() - last in 0 until BRIDGE_TTL }

    @Synchronized fun publish(
        local: String?,
        rooms: Map<ProfileId, List<String>>,
        peers: Map<String, String>,
        playback: Map<String, String>,
        routes: Map<String, String>,
    ) {
        val active = routes.filter { (id, token) -> id in peers && token.isNotBlank() }
            .takeIf { local != null && local == current() }.orEmpty()
        view = ManagedView(
            rooms = rooms.mapKeys { it.key.value },
            peers = peers.filterKeys { it in active },
            playback = playback.filterKeys { it in active },
            routes = active,
        )
        queue.removeAll { !view.accepts(it) }
        parked.values.removeAll { frame -> routes[frame.peer]?.let { it != frame.route } == true }
        if (local == null || local != current()) return
        val ready = parked.filter { (key, frame) -> key.first == local && view.accepts(frame) }
        for ((key, frame) in ready) {
            if (queue.size >= 16) break
            queue.addLast(frame)
            parked.remove(key)
        }
    }

    @Synchronized fun park(person: String, message: Routed) {
        if (message.raw.length <= BINDER_LIMIT) parked[person to message.peer] = message
    }

    @Synchronized fun drop(peer: String) {
        queue.removeAll { it.peer == peer }
        parked.keys.removeAll { it.second == peer }
        view = view.copy(peers = view.peers - peer, playback = view.playback - peer, routes = view.routes - peer)
    }

    @Synchronized fun offer(person: String, message: Routed) {
        if (current() == person && view.accepts(message) && queue.size < 16) queue.addLast(message)
    }

    @Synchronized fun poll(person: String, ready: Boolean): ManagedView {
        val who = person.takeIf { ready }
        if (current() != who || who == null) {
            queue.clear()
            view = ManagedView(rooms = view.rooms)
        }
        viewer = who
        last = clock()
        return view.copy(incoming = listOfNotNull(queue.removeFirstOrNull()))
    }
}

internal class ManagedOutbox {
    private data class Sent(val hash: String, val time: Long)
    private val sent = mutableMapOf<String, Sent>()
    private val queue = ArrayDeque<Routed>()
    var view = ManagedView()
        private set

    fun update(next: ManagedView) {
        sent.keys.removeAll { next.routes[it] != view.routes[it] }
        queue.removeAll { !next.accepts(it) }
        view = next.copy(incoming = emptyList())
    }

    fun media(peer: String, payload: String) {
        val frame = Routed(peer, Kind.MEDIA, payload, view.routes[peer] ?: return)
        if (view.accepts(frame) && queue.size < 16) queue.addFirst(frame)
    }

    fun personal(peer: String, route: String, payload: String, now: Long) {
        val frame = Routed(peer, Kind.PERSONAL, payload, route)
        if (!view.accepts(frame)) return
        val hash = payload.encodeUtf8().sha256().hex()
        val last = sent[peer]
        if (last != null && last.hash == hash && now - last.time < RETRY_MS) return
        queue.removeAll { it.peer == peer && it.kind == Kind.PERSONAL }
        if (queue.size < 16) {
            queue.addLast(frame)
            sent[peer] = Sent(hash, now)
        }
    }

    fun next(): List<Routed> = listOfNotNull(queue.removeFirstOrNull())
}

internal class ManagedService(private val onChange: (Boolean) -> Unit) {
    private var last: Boolean? = null
    val active get() = last == true

    fun update(active: Boolean) {
        if (last == active) return
        onChange(active)
        last = active
    }
}

internal class ManagedEndpoint(
    private val app: AppContainer,
    private val scope: CoroutineScope,
    private val data: SyncData,
    private val media: MediaHandoff,
    private val rooms: MutableStateFlow<Map<ProfileId, List<String>>>,
    private val mainSettings: MutableStateFlow<Boolean>,
    private val mainPlexPlayer: MutableStateFlow<Boolean>,
) {
    private val client = ManagedPickerClient(app.context)
    private val power = requireNotNull(app.context.getSystemService(PowerManager::class.java))
    private val users = requireNotNull(app.context.getSystemService(UserManager::class.java))
    private val local = OWNER_SEED.id.value
    private val outgoing = ManagedOutbox()
    private val imports = mutableMapOf<String, Job>()
    private val exports = mutableMapOf<String, Job>()
    private val mainJobs = mutableMapOf<String, Job>()
    private var appliedHouse: String? = null
    private var nextHold = 0L
    private var retryHold: Int? = null
    private val knownRoutes = mutableMapOf<String, String>()
    private val service = ManagedService { active ->
        if (active) PeerService.ensure(app.context)
        else app.context.stopService(Intent(app.context, PeerService::class.java))
    }
    private var nextSync = 0L

    fun start() {
        scope.launch {
            try {
                while (isActive) {
                    try {
                        if (foreground()) update() else leave()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        clear()
                    }
                    delay(if (outgoing.view.enabled || app.cameraAccess.inUse) 700 else 5_000)
                }
            } finally {
                leave()
            }
        }
    }

    private fun leave() {
        app.grantedCameras.drop()
        clear()
    }

    private fun foreground() = users.isUserForeground && users.isUserUnlocked && power.isInteractive

    fun send(peer: String, payload: String) {
        if (app.profileSession.managedReady.value && foreground()) outgoing.media(peer, payload)
    }

    private fun setView(next: ManagedView) {
        val old = outgoing.view.routes
        if (next.routes != old) {
            for ((peer, token) in old) {
                if (next.routes[peer] != token) {
                    imports.remove(peer)?.cancel()
                    exports.remove(peer)?.cancel()
                }
            }
            for ((peer, token) in next.routes) {
                val previous = knownRoutes.put(peer, token)
                if (pairingChanged(previous, token)) media.forget(peer)
            }
            nextSync = 0
        }
        outgoing.update(next)
        rooms.value = next.rooms.mapKeys { ProfileId(it.key) }
    }

    private fun clear(next: ManagedView = ManagedView(), keepButtons: Boolean = false) {
        if (!keepButtons) app.remoteControls.disconnectManaged()
        if (service.active) media.update(null, emptyMap(), false)
        setView(next)
        service.update(false)
    }

    private suspend fun update() {
        val ready = app.profileSession.managedReady.value
        if (!ready && service.active) clear(ManagedView(enabled = true, rooms = outgoing.view.rooms))
        val edit = if (ready) app.remoteControls.pendingEdit() else null
        val snapshot = if (ready) personal() else null
        val (sent, request) = ManagedPoll(ready, if (ready) outgoing.next() else emptyList(), edit, snapshot?.payload, app.grantedCameras.rejected()).fitted()
        retryHold = if (sent.personal == null) snapshot?.offset else null
        if (retryHold != null) nextHold = 0
        val reply = if (sent.outgoing.any { it.kind == Kind.PERSONAL }) {
            app.syncActivity.track { client.exchange(request) }
        } else client.exchange(request)
        val result = Json.decodeFromString<ManagedView>(reply)
        if (!foreground()) return leave()
        mainSettings.value = result.mainSettings
        app.grantedCameras.receive(result.cameras.takeIf { app.profileSession.managedReady.value }, app.cameraAccess.inUse)
        followMainPlexPlayer(result.plexPlayer)
        if (ready && app.profileSession.managedReady.value && result.buttons != null) {
            app.remoteControls.receiveManaged(result.buttons, edit)
        } else {
            app.remoteControls.disconnectManaged()
        }
        if (!result.enabled) return clear(keepButtons = true)
        if (!ready || !app.profileSession.managedReady.value) {
            return clear(ManagedView(enabled = true, rooms = result.rooms))
        }
        receiveFromMain(result)
        if (!service.active) {
            app.markPeerSyncUsed()
            if (!foreground() || !app.profileSession.managedReady.value) return clear()
            service.update(true)
        }
        val access = app.notificationAccess.enabled.value && app.notificationAccess.connected.value
        setView(result)
        media.update(local.takeIf { result.authorized.isNotEmpty() }, result.playback, access, result.authorized)
        for (item in result.incoming) {
            if (!result.accepts(item)) continue
            if (item.kind == Kind.MEDIA) media.incoming(item.peer, item.raw)
            else process(imports, item.peer, item.route) { source ->
                app.syncActivity.track {
                    data.receive(source, item.raw, mapOf(local to local), false, personalOnly = true)
                }
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (now < nextSync) return
        nextSync = now + HEARTBEAT_MS
        for ((peer, route) in result.routes) {
            process(exports, peer, route) { source ->
                val payload = data.export(source, setOf(local), false, personalOnly = true)
                outgoing.personal(peer, route, payload, SystemClock.elapsedRealtime())
            }
        }
    }

    private suspend fun personal(): SyncPage? {
        val now = SystemClock.elapsedRealtime()
        if (now < nextHold) return null
        nextHold = now + HEARTBEAT_MS
        return data.exportPage(MAIN_USER, setOf(local), false, personalOnly = true, retryOffset = retryHold)
            .takeIf { it.payload.length <= BINDER_LIMIT }
    }

    // Unlike the other house settings, this follows the main user even when no other TV is paired.
    private suspend fun followMainPlexPlayer(choice: Boolean?) {
        mainPlexPlayer.value = choice != null
        if (choice != null && app.settingsStore.settings.first().builtInPlexPlayer != choice) {
            app.settingsStore.setBuiltInPlexPlayer(choice)
        }
    }

    private fun receiveFromMain(result: ManagedView) {
        result.held?.let { held ->
            fromMain("held") { data.receive(MAIN_USER, held, mapOf(local to local), false, personalOnly = true) }
        }
        val house = result.house
        if (house != null && house != appliedHouse) {
            fromMain("house") {
                app.syncActivity.track { data.receive(MAIN_USER, house, emptyMap(), true) }
                appliedHouse = house
            }
        }
    }

    private fun fromMain(name: String, block: suspend () -> Unit) {
        if (mainJobs[name]?.isActive == true) return
        mainJobs[name] = scope.launch {
            if (!foreground() || !app.profileSession.managedReady.value) return@launch
            try {
                block()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                // The main user replies again on the next heartbeat.
            }
        }
    }

    // Provider checks can take longer than the bridge lease. Keep polling so a lock or relink cancels them.
    private fun process(jobs: MutableMap<String, Job>, peer: String, route: String, block: suspend (String) -> Unit) {
        if (jobs[peer]?.isActive == true) return
        jobs[peer] = scope.launch {
            if (outgoing.view.routes[peer] != route || !foreground() || !app.profileSession.managedReady.value) return@launch
            try {
                block("$peer/$route")
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                // The next periodic snapshot retries a failed read, write or grant validation.
            }
        }
    }
}
