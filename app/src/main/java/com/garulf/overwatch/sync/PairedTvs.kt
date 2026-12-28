package com.garulf.overwatch.sync

import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.data.SharedAccess
import com.garulf.overwatch.sync.data.SyncChoice
import com.garulf.overwatch.sync.data.SyncConflict
import com.garulf.overwatch.sync.data.SyncData
import com.garulf.overwatch.sync.data.sharedAccess
import com.garulf.overwatch.sync.data.SyncPreference
import com.garulf.overwatch.sync.lan.LanMessage
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.sync.lan.PeerLan
import com.garulf.overwatch.sync.media.MediaHandoff
import com.garulf.overwatch.web.PhoneAccessAddress
import com.garulf.overwatch.web.PhoneAccessStatus
import com.garulf.overwatch.web.phoneAddress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

internal class ExpiredSync : IllegalStateException()

internal data class PairingUi(
    val local: Directory? = null,
    val access: List<SharedAccess> = emptyList(),
    val directories: Map<String, Directory> = emptyMap(),
    val setups: Map<String, SetupScope> = emptyMap(),
    val invitations: Map<String, Plan> = emptyMap(),
    val waiting: Map<String, Plan> = emptyMap(),
    val links: Map<String, Agreement> = emptyMap(),
    val approvals: Map<String, Agreement> = emptyMap(),
    val tombstones: Set<String> = emptySet(),
    val outdated: Set<String> = emptySet(),
    val reviews: Map<String, List<SyncConflict>> = emptyMap(),
    val pending: Map<String, SyncChoice> = emptyMap(),
    val remoteReview: Set<String> = emptySet(),
    val live: Set<String> = emptySet(),
    val phoneAddresses: Map<String, PhoneAccessAddress> = emptyMap(),
    val message: String? = null,
) {
    private fun reviewing(peer: String, choice: SyncChoice) =
        peer in live && choice.conflict in reviews[peer].orEmpty()

    fun canResolve(peer: String, route: String, choice: SyncChoice) =
        peer !in pending && links[peer]?.route == route && reviewing(peer, choice)

    fun requireCurrent(
        peer: String,
        route: String,
        choice: SyncChoice?,
        enabled: Boolean,
        connection: Any,
        currentConnection: Any?,
    ) {
        if (!enabled || connection !== currentConnection || links[peer]?.route != route ||
            pending[peer] != choice || (choice != null && !reviewing(peer, choice))
        ) throw ExpiredSync()
    }
}

private data class LastPulse(val time: Long, val person: String?, val port: String)

private data class MediaState(
    val viewer: String?,
    val peers: Map<String, String>,
    val ready: Boolean,
    val access: Boolean,
)

internal class PairedTvs(private val app: AppContainer) {
    private val data: SyncData get() = app.syncData
    private val context = app.context
    private val scope = CoroutineScope(app.appScope.coroutineContext + Dispatchers.IO.limitedParallelism(1))
    private val users = requireNotNull(context.getSystemService(UserManager::class.java))
    private val power = requireNotNull(context.getSystemService(PowerManager::class.java))
    private val localRooms = MutableStateFlow<Map<ProfileId, List<String>>>(emptyMap())
    val rooms = localRooms.asStateFlow()
    private val localMainSettings = MutableStateFlow(false)
    val mainSettings: StateFlow<Boolean> = localMainSettings.asStateFlow()
    private val localMainPlexPlayer = MutableStateFlow(false)
    val mainPlexPlayer: StateFlow<Boolean> = localMainPlexPlayer.asStateFlow()
    private val localState = MutableStateFlow(PairingUi())
    val state = localState.asStateFlow()
    val lan = PeerLan(context, app.deviceName, scope)
    private val file = ProtectedFile(context, "links")
    private val edits = Mutex()
    private val presence = mutableMapOf<String, Presence>()
    private val connections = mutableMapOf<String, Any>()
    private val pendingAt = mutableMapOf<String, Long>()
    private val memory = SyncMemory()
    private val remoteLinks = mutableMapOf<String, String>()
    private val lastPulse = mutableMapOf<String, LastPulse>()
    private val nextSync = mutableMapOf<String, Long>()
    private val busy = mutableSetOf<String>()
    private val proposed = mutableMapOf<String, Pair<Plan, Long>>()
    // Starts off so nothing goes out before the stored switch loads.
    private val syncOn = app.settingsStore.tvSyncEnabled.stateIn(app.appScope, SharingStarted.Eagerly, false)
    private val bridge = ManagedBridge()
    private val secondary: ManagedEndpoint by lazy {
        ManagedEndpoint(app, scope, data, media, localRooms, localMainSettings, localMainPlexPlayer)
    }
    private val heldReplies = ConcurrentHashMap<String, String>()
    @Volatile private var houseCache: String? = null
    private var houseAt = 0L
    private var managing = false
    private var viewer: String? = null
    private var playbackPeers = emptyMap<String, String>()
    private var lastMedia = MediaState(null, emptyMap(), false, false)
    private var directoryAt = 0L
    private fun canControl(person: String): Boolean {
        if (!power.isInteractive || !users.isUserForeground || !users.isUserUnlocked) return false
        return if (app.managedUsers.secondary) app.profileSession.managedReady.value
        else readyLocal() == person
    }

    private val builtInPlex = app.settingsStore.settings.map { it.builtInPlexPlayer }
        .stateIn<Boolean?>(app.appScope, SharingStarted.Eagerly, null)

    val media: MediaHandoff = MediaHandoff(
        context, app.appScope, ::canControl, app.builtInPlayer, { builtInPlex.value == true },
    ) { peer, payload ->
        scope.launch {
            if (app.managedUsers.secondary) secondary.send(peer, payload)
            else if (peer in playbackPeers && readyLocal() == viewer && viewer != null) {
                relay(peer, viewer!!, Kind.MEDIA, payload)
            }
        }
    }.also { it.setPlex(app.plexAccount, app.plexRepository::sessions) }

    fun start() {
        scope.launch {
            if (app.managedUsers.secondary) {
                secondary.start()
                return@launch
            }
            if (!users.isSystemUser) return@launch
            handle {
                file.read()?.let { raw ->
                    val saved = decodeLinkBook(raw)
                    localState.update { it.copy(links = saved.links, approvals = saved.approvals, tombstones = saved.tombstones) }
                }
            }
            launch { lan.messages.collect { item -> handle { incoming(item) } } }
            launch {
                lan.state.map { it.peers }.distinctUntilChanged().collectLatest { peers ->
                    if (peers.isNotEmpty()) {
                        handle {
                            app.markPeerSyncUsed()
                            PeerService.ensure(context)
                        }
                    }
                }
            }
            if (app.hasUsedPeerSync()) lan.start()
            while (isActive) {
                if (managing || lan.state.value.peers.isNotEmpty() || lastPulse.isNotEmpty() || viewer != null ||
                    bridge.current() != null
                ) {
                    handle { refresh() }
                }
                delay(1_000)
            }
        }
    }

    private suspend fun handle(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            report("Couldn't sync with the other TV. Check your connection and linked profiles.")
        }
    }

    fun report(text: String?) = localState.update { it.copy(message = text) }

    fun manage(open: Boolean) {
        scope.launch {
            managing = open
            if (open) {
                lan.start()
                directoryAt = 0
                report(null)
            } else {
                lan.closePairing()
                val manual = state.value.waiting.filterValues { !it.automatic }
                for ((id, plan) in state.value.invitations + manual) {
                    send(id, Packet(Kind.REJECT, plan.id))
                }
                localState.update {
                    it.copy(
                        local = null, access = emptyList(), invitations = emptyMap(),
                        waiting = it.waiting - manual.keys, setups = emptyMap(),
                        directories = it.directories.filterKeys { id -> id in it.links || id in it.approvals },
                    )
                }
            }
        }
    }

    fun startSyncing(peer: String) = action {
        val local = directory()
        val remote = state.value.directories.getValue(peer)
        check(managing && peer !in state.value.waiting && peer !in state.value.approvals && peer !in state.value.links)
        val plan = invitationPlan(local, remote)
        check(plan.canApprove(local, remote))
        check(send(peer, Packet(Kind.PROPOSE, plan.id, payload = Json.encodeToString(plan))))
        localState.update { it.copy(waiting = it.waiting + (peer to plan)) }
    }

    private fun approve(peer: LanPeer, plan: Plan) {
        stage(peer.id, Agreement(peer.pairingId, plan.reversed()))
        send(peer.id, Packet(Kind.ACCEPT, plan.id))
    }

    fun respond(peer: String, plan: Plan, accept: Boolean) = action {
        check(managing && state.value.invitations[peer] == plan)
        if (accept) {
            check(plan.canApprove(state.value.directories.getValue(peer), directory()))
            val remote = lan.state.value.peers.single { it.id == peer }
            approve(remote, plan)
        } else send(peer, Packet(Kind.REJECT, plan.id))
        localState.update { it.copy(invitations = it.invitations - peer) }
    }

    private fun action(block: suspend () -> Unit) {
        scope.launch { handle { edits.withLock { block() } } }
    }

    fun resolve(peer: String, route: String, choice: SyncChoice) = action {
        if (!managing || !syncOn.value || !observeConnection(peer)) return@action
        val ui = state.value
        if (!ui.canResolve(peer, route, choice)) return@action
        check(send(peer, Packet(Kind.RETRY, ui.links.getValue(peer).plan.id)))
        memory.reread(peer)
        localState.update { it.copy(pending = it.pending + (peer to choice)) }
    }

    fun removeEverywhere(access: SharedAccess) = action {
        check(managing)
        data.removeEverywhere(access)
        nextSync.clear()
        directoryAt = 0
        report("Removed ${access.label} here. Linked TVs will update when they reconnect.")
    }

    fun disconnect(peer: String, forget: Boolean) = action {
        val link = state.value.links[peer]
        if (link != null) send(peer, Packet(Kind.DETACH, link.plan.id))
        if (forget) lan.forget(peer)
        remove(peer)
    }

    private suspend fun remove(peer: String) {
        save(peer, null)
        reset(peer)
        media.forget(peer)
        data.forget(peer)
    }

    private fun reset(peer: String) {
        presence.remove(peer)
        localRooms.value = roomsFor(lan.state.value.peers.associate { it.id to it.name }, presence, SystemClock.elapsedRealtime())
        playbackPeers = playbackPeers - peer
        pendingAt.remove(peer)
        remoteLinks.remove(peer)
        lastPulse.remove(peer)
        memory.forget(peer)
        nextSync.remove(peer)
        proposed.remove(peer)
        bridge.drop(peer)
        localState.update {
            it.copy(invitations = it.invitations - peer, waiting = it.waiting - peer, outdated = it.outdated - peer)
        }
        clearReview(peer)
    }

    private fun clearReview(peer: String) {
        localState.update {
            it.copy(
                reviews = it.reviews - peer, pending = it.pending - peer,
                remoteReview = it.remoteReview - peer, live = it.live - peer,
                phoneAddresses = it.phoneAddresses - peer,
            )
        }
    }

    private fun stage(peer: String, proposed: Agreement?) {
        val saved = state.value
        val approvals = if (proposed == null) saved.approvals - peer else saved.approvals + (peer to proposed)
        persist(saved.links, approvals, saved.tombstones)
    }

    private fun save(peer: String, link: Agreement?) {
        val saved = state.value
        val links = if (link == null) saved.links - peer else saved.links + (peer to link)
        val approvals = if (link == null || saved.approvals[peer]?.plan?.id == link.plan.id) {
            saved.approvals - peer
        } else saved.approvals
        persist(links, approvals, saved.tombstones)
    }

    private fun persist(links: Map<String, Agreement>, approvals: Map<String, Agreement>, tombstones: Set<String>) {
        val kept = pruneTombstones(tombstones, links.values + approvals.values)
        file.write(Json.encodeToString(LinkBook(links, approvals, kept)))
        localState.update { it.copy(links = links, approvals = approvals, tombstones = kept) }
    }

    fun linkedTvNames(person: ProfileId): List<String> {
        val links = state.value.links
        return lan.state.value.peers.filter { person.value in links[it.id]?.plan?.links.orEmpty() }.map { it.name }
    }

    suspend fun deletePerson(person: ProfileId, erase: suspend () -> Unit) = edits.withLock { tombstoned(person.value, erase) }

    private suspend fun tombstoned(person: String, erase: suspend () -> Unit) {
        val added = addTombstone(person)
        try {
            erase()
        } catch (failure: Throwable) {
            if (added) dropTombstone(person)
            throw failure
        }
    }

    private fun addTombstone(person: String): Boolean {
        val saved = state.value
        if (person in saved.tombstones) return false
        if ((saved.links.values + saved.approvals.values).none { person in it.plan.links }) return false
        persist(saved.links, saved.approvals, saved.tombstones + person)
        return true
    }

    private fun dropTombstone(person: String) {
        val saved = state.value
        persist(saved.links, saved.approvals, saved.tombstones - person)
    }

    private fun observeConnection(id: String): Boolean {
        val current = lan.connection(id)
        val previous = connections[id]
        if (previous != null && previous !== current) {
            reset(id)
            connections.remove(id)
            localState.update { it.copy(directories = it.directories - id, setups = it.setups - id) }
        }
        if (current == null) return false
        connections[id] = current
        return true
    }

    private fun activate(peer: String, plan: Plan) {
        val trusted = lan.state.value.peers.single { it.id == peer }
        val previous = state.value.links[peer]
        if (previous != null && previous.pairing == trusted.pairingId) {
            clearReview(peer)
            presence.remove(peer)
            remoteLinks.remove(peer)
            memory.forget(peer)
            nextSync.remove(peer)
            val fresh = (previous.fresh + newlyMet(previous.plan, plan)).filterTo(linkedSetOf()) { it in plan.links }
            save(peer, previous.copy(pairing = trusted.pairingId, plan = plan, fresh = fresh))
        } else {
            reset(peer)
            media.forget(peer)
            save(peer, Agreement(trusted.pairingId, plan))
        }
        localState.update { it.copy(waiting = it.waiting - peer) }
        pulse(trusted, currentViewer(), SystemClock.elapsedRealtime(), force = true)
    }

    private suspend fun directory(): Directory {
        val current = app.settingsStore.settingsForSync()
        val secrets = app.secretStore.secretsForSync()
        val accounts = buildList {
            current.plexServer?.let { add("Plex · " + it.name.take(64)) }
            if (secrets.steamKey != null) add("Steam")
            if (secrets.gridKey != null) add("SteamGridDB")
            current.profiles.forEach { person ->
                secrets.youtubeAccounts[person.id.value]?.let {
                    add("YouTube · " + person.name + " · " + (it.accountTitle ?: "Connected").take(60))
                }
            }
        }
        val summary = listOf(
            current.location?.name?.take(48) ?: "No weather location",
            current.unit.name.lowercase(), current.appsOrder.name.lowercase().replace('_', ' '),
            "sounds " + if (current.uiSounds) "on" else "off",
            "notifications " + if (current.showToasts) "on" else "off",
        ).joinToString(" · ")
        return Directory(
            current.profiles.map(::PickerPerson), app.managedUsers.linked.value.map { it.value }.toSet(), accounts, summary,
            absentTombstones(state.value.tombstones, current.profiles.map { it.id.value }),
        )
    }

    private fun send(peer: String, packet: Packet): Boolean {
        if (!syncAllows(packet.kind, syncOn.value)) return false
        if (peer in state.value.outdated && packet.kind != Kind.DIRECTORY) return false
        val connection = lan.state.value.peers.firstOrNull { it.id == peer } ?: return false
        if (packet.kind !in setOf(Kind.PROPOSE, Kind.ACCEPT, Kind.REJECT, Kind.DIRECTORY)) {
            val current = state.value.links[peer] ?: return false
            if (connection.pairingId != current.pairing || packet.link != current.plan.id) return false
        }
        return lan.send(peer, Json.encodeToString(packet.stamped()), connection.pairingId)
    }

    private fun readyLocal(): String? {
        if (!users.isUserForeground || !users.isUserUnlocked || !power.isInteractive) return null
        return app.profileSession.confirmed.value?.value
    }

    private fun currentViewer(): String? {
        if (!power.isInteractive) return null
        return if (users.isUserForeground) readyLocal() else bridge.current()
    }

    private fun pulse(peer: LanPeer, active: String?, now: Long, force: Boolean = false) {
        val link = state.value.links[peer.id]?.takeIf { it.pairing == peer.pairingId } ?: return
        val person = active?.takeIf { !link.initial && it in link.plan.links && link.conflicts.isEmpty() }
        val running = app.phoneAccess.status.value as? PhoneAccessStatus.Running
        val port = running?.address?.port?.takeIf { readyLocal() != null }?.toString().orEmpty()
        val previous = lastPulse[peer.id]
        if (!force && previous != null && previous.person == person && previous.port == port && now - previous.time < HEARTBEAT_MS) return
        val packet = Packet(
            Kind.PULSE, link.plan.id, person, payload = port,
            playback = link.plan.playback, reviewing = link.conflicts.isNotEmpty(),
        )
        if (send(peer.id, packet)) {
            lastPulse[peer.id] = LastPulse(now, person, port)
        }
    }

    private suspend fun refresh() {
        val connected = lan.state.value.connected
        val now = SystemClock.elapsedRealtime()
        for (id in connections.keys.toList() - connected) observeConnection(id)
        val peers = lan.state.value.peers.filter { it.id in connected && observeConnection(it.id) }
        if (memory.switch(syncOn.value)) resumeSync(peers)
        val live = presence.filterValues { syncOn.value && now - it.time in 0 until PRESENCE_TTL_MS }.keys
        if (live != state.value.live) localState.update { ui ->
            ui.copy(
                live = live, pending = ui.pending.filterKeys { it in live }, remoteReview = ui.remoteReview.intersect(live),
                phoneAddresses = ui.phoneAddresses.filterKeys { it in live },
            )
        }
        val active = if (state.value.links.isEmpty()) null else currentViewer()
        if ((managing || syncOn.value || state.value.links.isNotEmpty()) && now >= directoryAt) {
            val local = directory()
            val access = if (managing) app.secretStore.secretsForSync().sharedAccess() else null
            if (managing && access != null) localState.update { it.copy(local = local, access = access) }
            val payload = Json.encodeToString(local)
            for (peer in peers) {
                if (!managing && !syncOn.value && peer.id !in state.value.links) continue
                val setup = lan.state.value.offer?.takeIf { it.availableTo(peer, now) }?.scope
                send(peer.id, Packet(Kind.DIRECTORY, payload = payload, setup = setup))
            }
            directoryAt = now + if (managing) 3_000 else HEARTBEAT_MS
        }
        if (syncOn.value) edits.withLock { replan(peers, now) }
        refreshHouse(now)
        for (peer in peers) {
            val approved = state.value.approvals[peer.id]
            if (approved != null && approved.pairing == peer.pairingId && now >= (pendingAt[peer.id] ?: 0)) {
                send(peer.id, Packet(Kind.ACCEPT, approved.plan.id))
                pendingAt[peer.id] = now + HEARTBEAT_MS
            }
            pulse(peer, active, now)
            val link = state.value.links[peer.id] ?: continue
            if (peer.pairingId != link.pairing || remoteLinks[peer.id] != link.plan.id) continue
            if (now >= (nextSync[peer.id] ?: 0) && busy.add(peer.id)) {
                nextSync[peer.id] = now + HEARTBEAT_MS
                scope.launch {
                    try {
                        handle { edits.withLock { export(peer.id, link.plan.id) } }
                    } finally {
                        busy.remove(peer.id)
                    }
                }
            }
        }
        refreshMedia(peers, active, now)
    }

    private fun resumeSync(peers: List<LanPeer>) {
        nextSync.clear()
        for (peer in peers) {
            val link = state.value.links[peer.id]?.takeIf { it.pairing == peer.pairingId } ?: continue
            send(peer.id, Packet(Kind.RETRY, link.plan.id))
        }
    }

    private suspend fun refreshHouse(now: Long) {
        if (state.value.links.isEmpty() || !syncOn.value) {
            houseCache = null
            return
        }
        if (now < houseAt) return
        houseAt = now + HEARTBEAT_MS
        houseCache = try {
            data.exportHouse()
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun replan(peers: List<LanPeer>, now: Long) {
        val ownId = lan.state.value.ownId
        var local: Directory? = null
        for (peer in peers) {
            val id = peer.id
            val current = state.value
            if (!proposes(ownId, id) || id in current.waiting || id in current.approvals || id in current.outdated) continue
            val remote = current.directories[id] ?: continue
            val link = current.links[id]
            if (link != null && link.pairing != peer.pairingId) continue
            val hosted = lan.state.value.offer?.takeIf { it.availableTo(peer, now) }?.scope
            val setup = if (link == null) hosted ?: current.setups[id] else null
            val here = local ?: directory().also { local = it }
            val next = when {
                link != null -> autoPlan(here, remote, link.plan)
                setup != null -> autoPlan(here, remote, null).copy(preferHere = hosted != null).reviewed(here, remote)
                else -> firstLinkPlan(here, remote)
            }
            if (link != null && next.sameAs(link.plan) || !next.valid(here, remote)) continue
            val last = proposed[id]
            if (last != null && last.first.sameAs(next) && now < last.second + HEARTBEAT_MS) continue
            if (!send(id, Packet(Kind.DIRECTORY, payload = Json.encodeToString(here), setup = hosted))) continue
            if (!send(id, Packet(Kind.PROPOSE, next.id, payload = Json.encodeToString(next), setup = setup))) continue
            proposed[id] = next to now
            localState.update { it.copy(waiting = it.waiting + (id to next)) }
        }
    }

    private fun refreshMedia(peers: List<LanPeer>, active: String?, now: Long) {
        val names = peers.associate { it.id to it.name }
        val rooms = roomsFor(names, presence, now)
        localRooms.value = rooms
        viewer = active
        playbackPeers = mediaPeers(active, state.value.links, names - state.value.remoteReview - state.value.outdated, syncOn.value)
        bridge.publish(active, rooms, playbackPeers, playbackPeers, playbackPeers.mapValues { (id, _) ->
            state.value.links.getValue(id).route
        })
        val allowed = readyLocal()?.takeIf { id ->
            state.value.links.values.any {
                !it.initial && it.plan.playback && id in it.plan.links && it.conflicts.isEmpty()
            }
        }
        val access = app.notificationAccess.enabled.value && app.notificationAccess.connected.value
        val mediaState = MediaState(
            allowed, if (allowed == null) emptyMap() else playbackPeers, allowed != null && canControl(allowed), access,
        )
        if (mediaState != lastMedia) {
            lastMedia = mediaState
            media.update(mediaState.viewer, mediaState.peers, access = mediaState.access)
        }
    }

    private suspend fun export(peer: String, linkId: String) {
        val link = state.value.links[peer]?.takeIf { it.plan.id == linkId } ?: return
        val plan = link.plan
        val local = directory()
        val page = data.exportPage(peer, plan.links.keys, plan.settings, local.managed)
        val hash = page.payload.encodeUtf8().sha256().hex()
        if (memory.isSent(peer, hash, page.offset)) return
        val sent = app.syncActivity.track { send(peer, Packet(Kind.DATA, linkId, payload = page.payload)) }
        if (sent) {
            val changed = memory.markSent(peer, hash, page.offset)
            if (changed && link.conflicts.isNotEmpty()) {
                memory.reread(peer)
                send(peer, Packet(Kind.RETRY, linkId))
            }
        }
    }

    private suspend fun apply(peer: String, packet: Packet, connection: Any) {
        if (!syncOn.value || lan.connection(peer) !== connection) return
        val match = state.value.links[peer]?.takeIf { it.plan.id == packet.link } ?: return
        val choice = state.value.pending[peer]
        try {
            applyData(peer, packet, connection, match, choice)
        } catch (_: ExpiredSync) {
            observeConnection(peer)
        } finally {
            if (choice != null) localState.update { it.copy(pending = it.pending - peer) }
        }
    }

    private suspend fun applyData(peer: String, packet: Packet, connection: Any, match: Agreement, choice: SyncChoice?) {
        val plan = match.plan
        removePeople(plan.removeHere)
        if (plan.addHere.isNotEmpty()) {
            val people = data.inspectProfiles(packet.payload).associateBy { it.id.value }
            val adds = plan.addHere.associateWith { people[plan.links.getValue(it)] }
            var waiting = plan.addHere
            app.settingsStore.updateProfiles { current ->
                val (list, left) = addPending(current, adds)
                waiting = left
                list
            }
            if (waiting != plan.addHere) save(peer, match.copy(plan = plan.copy(addHere = waiting)))
        }
        val hash = packet.payload.encodeUtf8().sha256().hex()
        if (memory.isReceived(peer, hash)) return
        val local = directory()
        if (plan.links.keys.any { local.person(it) == null }) return
        val winner = if (plan.preferHere) SyncPreference.LOCAL else SyncPreference.REMOTE
        val setup = if (match.initial) winner else SyncPreference.MERGE
        val conflicts = app.syncActivity.track {
            data.receive(
                peer, packet.payload, plan.links, plan.settings, setup, local.managed,
                firstMeeting = match.fresh.associateWith { winner }, choice = choice,
            ) {
                state.value.requireCurrent(peer, match.route, choice, syncOn.value, connection, lan.connection(peer))
            }
        }
        val met = if (match.fresh.isEmpty()) emptySet() else data.inspectProfiles(packet.payload).map { it.id.value }.toSet()
        save(peer, match.copy(
            plan = plan.copy(addHere = emptySet()), initial = false,
            synced = System.currentTimeMillis(), conflicts = conflicts.map { it.label },
            fresh = match.fresh.filterTo(linkedSetOf()) { plan.links[it] !in met },
        ))
        if (lan.connection(peer) !== connection) return
        localState.update {
            it.copy(
                reviews = if (conflicts.isEmpty()) it.reviews - peer else it.reviews + (peer to conflicts),
            )
        }
        if (match.conflicts.isEmpty() != conflicts.isEmpty()) lastPulse.remove(peer)
        memory.markReceived(peer, hash)
        nextSync.remove(peer)
        directoryAt = 0
    }

    private suspend fun removePeople(ids: Set<String>) {
        val separate = app.managedUsers.linked.value
        val existing = app.settingsStore.settingsForSync().profiles.map { it.id }
        for (id in ids.map(::ProfileId)) {
            if (id !in existing || id in separate) continue
            tombstoned(id.value) { app.profileRepository.remove(id) }
        }
    }

    private suspend fun incoming(item: LanMessage) {
        val id = item.id
        val peer = lan.state.value.peers.singleOrNull { it.id == id && it.pairingId == item.pairingId } ?: return
        if (!observeConnection(id)) return
        val connection = connections.getValue(id)
        val message = Json.decodeFromString<Packet>(item.payload)
        if (message.outdated()) {
            if (id !in state.value.outdated) {
                reset(id)
                localState.update { it.copy(outdated = it.outdated + id, directories = it.directories - id, setups = it.setups - id) }
            }
            return
        }
        if (id in state.value.outdated) localState.update { it.copy(outdated = it.outdated - id) }
        if (!syncAllows(message.kind, syncOn.value)) return
        when (message.kind) {
            Kind.DIRECTORY -> if (managing || syncOn.value || id in state.value.links || id in state.value.approvals) {
                val other = Json.decodeFromString<Directory>(message.payload)
                require(other.valid())
                localState.update {
                    val setups = if (message.setup == null) it.setups - id else it.setups + (id to message.setup)
                    val ended = id in it.setups && id !in setups && id !in it.waiting && id !in it.links && id !in it.approvals
                    it.copy(
                        directories = it.directories + (id to other), setups = setups,
                        message = if (ended) "Setup ended. New sync choices need approval on both TVs." else it.message,
                    )
                }
            }
            Kind.PROPOSE -> edits.withLock {
                val plan = Json.decodeFromString<Plan>(message.payload)
                val other = state.value.directories[id]
                val link = state.value.links[id]?.takeIf { it.pairing == peer.pairingId }
                val joining = link == null && message.setup != null && state.value.setups[id] == message.setup && plan.preferHere
                val setupOpen = lan.state.value.offer?.availableTo(peer, SystemClock.elapsedRealtime()) == true
                val firstLink = link == null && message.setup == null && syncOn.value && other != null && !setupOpen
                if (plan.automatic && (link != null || joining || firstLink)) {
                    val mine = if (other != null) directory() else null
                    val agreed = joining || firstLink && mine != null && agreesOnFirstLink(plan, checkNotNull(other), mine)
                    val accepted = other != null && mine != null && plan.id == message.link && id !in state.value.waiting &&
                        autoAccepts(
                            plan.reversed(), mine, other, link?.plan, syncOn.value,
                            setup = agreed, fromLowerId = proposes(id, lan.state.value.ownId),
                        )
                    if (accepted) {
                        approve(peer, plan)
                        directoryAt = 0
                    } else send(id, Packet(Kind.REJECT, plan.id))
                } else {
                    val local = if (managing && other != null) directory() else null
                    val offer = lan.state.value.offer
                    when {
                        !managing || other == null || local == null || plan.id != message.link ||
                            id in state.value.waiting || id in state.value.invitations || id in state.value.approvals ||
                            !plan.canApprove(other, local) -> send(id, Packet(Kind.REJECT, plan.id))
                        message.setup == null -> localState.update { it.copy(invitations = it.invitations + (id to plan)) }
                        offer != null && offer.availableTo(peer, SystemClock.elapsedRealtime()) &&
                            offer.scope == message.setup && offer.scope.allows(plan) && id !in state.value.links -> {
                            approve(peer, plan)
                            lan.finishSetup(offer)
                            directoryAt = 0
                        }
                        else -> send(id, Packet(Kind.REJECT, plan.id))
                    }
                }
            }
            Kind.REJECT -> edits.withLock {
                if (state.value.approvals[id]?.plan?.id == message.link) stage(id, null)
                val automatic = state.value.waiting[id]?.takeIf { it.id == message.link }?.automatic == true
                localState.update {
                    it.copy(
                        waiting = it.waiting.filterValues { plan -> plan.id != message.link },
                        invitations = it.invitations.filterValues { plan -> plan.id != message.link },
                        message = if (automatic) it.message else "Pairing choices changed or setup expired. Review what to sync again.",
                    )
                }
            }
            Kind.ACCEPT -> edits.withLock {
                val waiting = state.value.waiting[id]
                val other = state.value.directories[id]
                when {
                    state.value.links[id]?.plan?.id == message.link -> pulse(peer, currentViewer(), SystemClock.elapsedRealtime(), force = true)
                    waiting != null && waiting.automatic && waiting.id == message.link && other != null &&
                        waiting.valid(directory(), other) && state.value.waiting[id] == waiting -> {
                        activate(id, waiting)
                        lan.state.value.offer?.takeIf { it.availableTo(peer, SystemClock.elapsedRealtime()) }?.let(lan::finishSetup)
                        directoryAt = 0
                    }
                    waiting != null && waiting.id == message.link && other != null && waiting.canApprove(directory(), other) &&
                        managing && state.value.waiting[id] == waiting -> activate(id, waiting)
                    else -> {
                        send(id, Packet(Kind.REJECT, message.link))
                        localState.update { it.copy(waiting = it.waiting - id) }
                    }
                }
            }
            Kind.PULSE -> {
                if (state.value.approvals[id]?.plan?.id == message.link) edits.withLock {
                    val accepted = state.value.approvals[id]
                    if (accepted != null && accepted.pairing == item.pairingId && accepted.plan.id == message.link) {
                        activate(id, accepted.plan)
                    }
                }
                val link = state.value.links[id] ?: return
                if (link.pairing != item.pairingId || link.plan.id != message.link) return
                val now = SystemClock.elapsedRealtime()
                if (message.reviewing && id !in state.value.remoteReview && link.conflicts.isEmpty()) {
                    memory.reread(id)
                    send(id, Packet(Kind.RETRY, link.plan.id))
                }
                val address = phoneAddress(lan.address(id, connection), message.payload)
                localState.update {
                    it.copy(
                        live = it.live + id,
                        remoteReview = if (message.reviewing) it.remoteReview + id else it.remoteReview - id,
                        phoneAddresses = if (address == null) it.phoneAddresses - id else it.phoneAddresses + (id to address),
                    )
                }
                presence[id] = Presence(linkedViewer(link, message), now, message.playback)
                if (remoteLinks.put(id, message.link) == null) pulse(peer, currentViewer(), now, force = true)
            }
            else -> {
                val link = state.value.links[id] ?: return
                if (link.pairing != item.pairingId || link.plan.id != message.link) return
                if (id in state.value.remoteReview && (message.kind == Kind.PERSONAL || message.kind == Kind.MEDIA)) return
                when (message.kind) {
                    Kind.DETACH -> edits.withLock { if (state.value.links[id]?.plan?.id == message.link) remove(id) }
                    Kind.RETRY -> {
                        memory.resend(id)
                        nextSync.remove(id)
                    }
                    Kind.DATA -> scope.launch {
                        handle {
                            try {
                                edits.withLock { apply(id, message, connection) }
                            } catch (failure: Exception) {
                                send(id, Packet(Kind.RETRY, message.link))
                                throw failure
                            }
                        }
                    }
                    Kind.PERSONAL -> {
                        val local = linkedViewer(link, message) ?: return
                        if (currentViewer() != local || presence[id]?.viewer != local) return
                        if (!users.isUserForeground) bridge.offer(local, Routed(id, message.kind, message.payload, link.route))
                    }
                    Kind.MEDIA -> {
                        val local = linkedViewer(link, message) ?: return
                        if (link.initial || !link.plan.playback) return
                        val foreground = users.isUserForeground
                        val frame = Routed(id, message.kind, message.payload, link.route)
                        if (!foreground && currentViewer() == local && id in playbackPeers) {
                            bridge.offer(local, frame)
                            return
                        }
                        val separate = ProfileId(local) in app.managedUsers.linked.value
                        when (mediaRoute(local, viewer, foreground, separate, bridge.current())) {
                            MediaRoute.LIVE -> media.incoming(id, message.payload)
                            MediaRoute.PARK -> media.park(local, id, peer.name, message.payload)
                            MediaRoute.HOLD_FOR_USER -> bridge.park(local, frame)
                            MediaRoute.DROP -> return
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun relay(id: String, local: String, kind: Kind, raw: String) {
        val link = state.value.links[id] ?: return
        if (id in state.value.remoteReview || link.conflicts.isNotEmpty() || local !in link.plan.links) return
        if (kind == Kind.MEDIA && (id !in playbackPeers || !link.plan.playback)) return
        if (kind != Kind.MEDIA && kind != Kind.PERSONAL) return
        if (kind == Kind.PERSONAL && ProfileId(local) !in app.managedUsers.linked.value) return
        if ((kind == Kind.PERSONAL && presence[id]?.viewer != local) || currentViewer() != local) return
        send(id, Packet(kind, link.plan.id, local, raw))
    }

    fun exchange(caller: ProfileId, request: String): String {
        val poll = Json.decodeFromString<ManagedPoll>(request)
        val enabled = state.value.links.isNotEmpty() && syncOn.value && power.isInteractive && !users.isUserForeground
        val result = bridge.poll(caller.value, poll.ready && enabled)
        if (enabled && poll.ready) {
            poll.outgoing.take(8).filter(result::accepts).forEach { frame ->
                scope.launch {
                    if (state.value.links[frame.peer]?.route == frame.route) {
                        relay(frame.peer, caller.value, frame.kind, frame.raw)
                    }
                }
            }
            val personal = poll.personal
            if (personal != null && caller in app.managedUsers.linked.value) hold(caller.value, personal)
        }
        val authorized = state.value.links.filter { (peer, link) ->
            peer !in state.value.outdated && peer !in state.value.remoteReview &&
                caller.value in link.plan.links && link.plan.playback && !link.initial && link.conflicts.isEmpty()
        }.keys
        // The same TV's owner supplies the caller's buttons even when no peer TVs are connected.
        val buttons = app.remoteControls.forManaged(caller, poll.buttons.takeIf { poll.ready })
        val cameras = if (poll.ready) app.frigate.grantFor(caller, app.cameraPeople.value, poll.rejectedCameraToken) else null
        val held = if (enabled) heldReplies.remove(caller.value) else null
        val (sent, reply) = result.copy(
            enabled = enabled, authorized = authorized, buttons = buttons,
            held = held, house = houseCache.takeIf { enabled }, mainSettings = enabled,
            plexPlayer = builtInPlex.value, cameras = cameras,
        ).fitted()
        if (held != null && sent.held == null) heldReplies.putIfAbsent(caller.value, held)
        return reply
    }

    private fun hold(person: String, personal: String) {
        scope.launch {
            try {
                heldReplies[person] = data.holdPersonal(person, personal)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                heldReplies.remove(person)
            }
        }
    }
}
