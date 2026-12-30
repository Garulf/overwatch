package com.garulf.overwatch.sync.media

import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

internal const val TRANSFER_MS = 45_000L
private const val OFFER_MS = 25_000L
private const val ADVERTISE_MS = 10_000L
private const val ACK_MS = 5_000L
private const val POSITION_TOLERANCE_MS = 3_000L
private const val PLAYING_MS = 750L

@Serializable
internal sealed interface Packet {
    @Serializable data class Update(val offer: Offer?, val finished: String? = null) : Packet
    @Serializable data class Request(val reference: String, val id: String) : Packet
    @Serializable data class Ready(val id: String, val offer: Offer, val grant: String) : Packet
    @Serializable data class Confirm(val id: String, val grant: String) : Packet
    @Serializable data class Cancel(val id: String) : Packet
    @Serializable data class Result(val id: String, val stopped: Boolean) : Packet
}

private data class Source(val last: Playback, val at: Long, val offer: Offer)
private data class Live(val seen: Long, val offer: Offer)
private class Grant(val peer: String, val id: String, val nonce: String, val until: Long, val reference: String)
private class Stopping(val grant: Grant, val token: Any, val until: Long)

private class Move(val peer: String, val room: String, val original: Offer, val until: Long) {
    val id = newId()
    var selected: Offer? = null
    var grant: String? = null
    var launched = false
    var seekUntil: Long? = null
    var firstPlaying: Playback? = null
    var playingAt = 0L
    var waitingUntil: Long? = null
}

/** All entry points run on the main dispatcher, including media callbacks and deadlines. */
internal class TransferEngine(
    private val players: Players,
    private val now: () -> Long,
    private val send: (String, Packet) -> Unit,
    private val message: (String) -> Unit,
    private val save: (String, Bookmark?) -> Unit,
) {
    private val currentCard = MutableStateFlow<ResumeCard?>(null)
    val card = currentCard.asStateFlow()
    private var viewer: String? = null
    private var peers = emptyMap<String, String>()
    private var allowed = false
    private val live = mutableMapOf<String, Live>()
    private var saved: Bookmark? = null
    private var local: Source? = null
    private var lastAdvertised = 0L
    private var grant: Grant? = null
    private var stopping: Stopping? = null
    private var move: Move? = null
    private val owners = mutableMapOf<Any, Pair<String, Track>>()
    private var dismissed: String? = null

    val busy: Boolean get() = move != null || grant != null || stopping != null

    fun update(viewer: String?, peers: Map<String, String>, access: Boolean) {
        val changed = viewer != this.viewer
        val removed = this.peers.keys - peers.keys
        if (changed || !access) {
            if (changed) {
                saved = null
                dismissed = null
            }
            clearTransfers()
        } else {
            removed.forEach(live::remove)
            if (move?.peer in removed) cancel()
            if (grant?.peer in removed) grant = null
            if (stopping?.grant?.peer in removed) stopping = null
        }
        val refresh = (peers.keys - this.peers.keys).isNotEmpty()
        this.viewer = viewer
        this.peers = peers
        allowed = viewer != null && access
        if (peers.isEmpty()) invalidate()
        if (refresh) lastAdvertised = -ADVERTISE_MS
        tick()
    }

    fun restore(person: String, bookmark: Bookmark) {
        if (viewer == person && saved == null && bookmark.offer.valid() && checkAccess()) {
            saved = bookmark
            render()
        }
    }

    fun forget(peer: String) {
        if (saved?.peer == peer) remember(null)
        update(viewer, peers - peer, allowed)
    }

    private fun remember(bookmark: Bookmark?) {
        val person = viewer ?: return
        val old = saved
        saved = bookmark
        if (bookmark == null || old?.offer?.reference != bookmark.offer.reference ||
            old.offer.positionMs != bookmark.offer.positionMs
        ) save(person, bookmark)
    }

    fun interrupted(token: Any) {
        if (local?.last?.token == token) invalidate()
        if (move?.firstPlaying?.token == token && move?.waitingUntil == null) fail()
    }

    private fun invalidate() {
        if (local != null) peers.keys.forEach { send(it, Packet.Update(null)) }
        local = null
        grant = null
    }

    private fun clearTransfers() {
        live.clear()
        invalidate()
        stopping = null
        cancel()
        currentCard.value = null
    }

    private fun permitted() = allowed && viewer?.let(players::canControl) == true

    private fun checkAccess(): Boolean {
        if (permitted()) return true
        clearTransfers()
        return false
    }

    fun tick() {
        if (!checkAccess()) return
        val at = now()
        live.entries.removeAll { at - it.value.seen >= OFFER_MS }
        move?.let { if (at >= (it.waitingUntil ?: it.until)) fail() }
        grant?.let { if (at >= it.until) grant = null }
        if (peers.isNotEmpty() || move != null) {
            val sessions = players.sessions()
            if (sessions == null) return clearTransfers()
            owners.entries.removeAll { (token, owner) ->
                sessions.none { it.token == token && (it.track == null || owner.second.matches(it.track)) }
            }
            observeStop(sessions, at)
            if (move != null) {
                observeMove(sessions, at)
                if (!checkAccess()) return
            }
            if (peers.isNotEmpty()) advertise(sessions, at)
        }
        render()
    }

    private fun advertise(sessions: List<Playback>, at: Long) {
        val session = sessions.singleOrNull { it.state != PlayerState.STOPPED }
        if (session == null || !session.transferable() || stopping != null || move != null) {
            invalidate()
            return
        }
        val track = checkNotNull(session.track)
        val owner = owners.getOrPut(session.token) { checkNotNull(viewer) to track }
        if (owner.first != viewer) return invalidate()
        val before = local
        val continuous = before != null && before.last.continues(session, at - before.at)
        if (!continuous) invalidate()
        val offer = Offer(
            local?.offer?.reference ?: newId(), track, session.positionMs,
            session.state == PlayerState.PLAYING, session.canStop,
        )
        if (offer.finished || !offer.valid()) {
            if (continuous && offer.finished) peers.keys.forEach { send(it, Packet.Update(null, offer.reference)) }
            invalidate()
            return
        }
        local = Source(session, at, offer)
        if (!continuous || at - lastAdvertised >= ADVERTISE_MS || before?.offer?.canStop != offer.canStop) {
            lastAdvertised = at
            peers.keys.forEach { send(it, Packet.Update(offer)) }
        }
    }

    private fun render() {
        if (!allowed) {
            currentCard.value = null
            return
        }
        val person = viewer ?: return
        val localTrack = local?.offer?.track
        val active = live.entries.sortedByDescending { it.value.seen }.firstNotNullOfOrNull { (peer, observed) ->
            val offer = observed.offer
            val player = players.target(offer.track)
            if (player == null || offer.reference == dismissed || localTrack?.matches(offer.track) == true) null
            else offer.card(player, peers[peer] ?: return@firstNotNullOfOrNull null, true, person, players.resumes(offer))
        }
        currentCard.value = active ?: saved?.let {
            val offer = it.offer
            if (offer.reference == dismissed || localTrack?.matches(offer.track) == true) return@let null
            players.target(offer.track)?.let { player -> offer.card(player, it.room, false, person, players.resumes(offer)) }
        }
    }

    fun receive(peer: String, packet: Packet) {
        if (peer !in peers || !checkAccess()) return
        when (packet) {
            is Packet.Update -> {
                val offer = packet.offer
                if (offer == null) {
                    live.remove(peer)
                    if (saved?.peer == peer && saved?.offer?.reference == packet.finished) remember(null)
                } else if (offer.valid() && !offer.finished && players.target(offer.track) != null) {
                    live[peer] = Live(now(), offer)
                    if (offer.reference != dismissed) remember(Bookmark(peer, peers.getValue(peer), offer))
                }
                render()
            }
            is Packet.Request -> {
                tick()
                val offered = local?.offer
                if (packet.id.length != 36) return
                if (offered == null || offered.reference != packet.reference || busy) {
                    send(peer, Packet.Result(packet.id, false))
                    return
                }
                val permit = Grant(peer, packet.id, newId(), now() + TRANSFER_MS, offered.reference)
                if (offered.canResume && offered.canStop) grant = permit
                send(peer, Packet.Ready(packet.id, offered, permit.nonce))
            }
            is Packet.Ready -> {
                val pending = move ?: return
                if (peer != pending.peer || pending.id != packet.id || pending.selected != null) return
                val offer = packet.offer
                if (now() >= pending.until || !offer.valid() || offer.finished || packet.grant.length != 36 ||
                    pending.original.reference != offer.reference || !pending.original.track.matches(offer.track) ||
                    pending.original.canStop != offer.canStop || pending.original.canResume != offer.canResume
                ) return fail()
                if (offer.canResume && offer.canStop) pending.grant = packet.grant
                start(pending, offer)
            }
            is Packet.Confirm -> confirm(peer, packet)
            is Packet.Cancel -> {
                val pending = grant ?: return
                if (pending.peer == peer && pending.id == packet.id) grant = null
            }
            is Packet.Result -> {
                val pending = move ?: return
                if (peer != pending.peer || pending.id != packet.id) return
                if (pending.waitingUntil == null || !packet.stopped) return fail()
                cancel()
                render()
            }
        }
    }

    fun resume(card: ResumeCard) {
        if (card != currentCard.value || !checkAccess()) return
        if (busy) {
            message("A playback transfer is already in progress.")
            return
        }
        if (!canLaunch()) {
            message("Couldn’t start ${card.app} here.")
            return
        }
        val pair = if (card.live) {
            val entry = live.entries.singleOrNull { it.value.offer.reference == card.id } ?: return
            if (now() - entry.value.seen >= OFFER_MS) return
            entry.key to entry.value.offer
        } else {
            val bookmark = saved?.takeIf { it.offer.reference == card.id } ?: return
            bookmark.peer to bookmark.offer
        }
        val pending = Move(pair.first, card.room, pair.second, now() + TRANSFER_MS)
        move = pending
        if (card.live) send(pair.first, Packet.Request(pair.second.reference, pending.id)) else start(pending, pair.second)
    }

    private fun canLaunch() = players.sessions()?.none {
        it.state == PlayerState.PLAYING || it.state == PlayerState.BUFFERING
    } == true

    private fun start(pending: Move, offer: Offer) {
        if (!canLaunch()) return fail()
        pending.selected = offer
        fun valid() = move === pending && !pending.launched && permitted() && now() < pending.until
        players.open(offer, ::valid) { started ->
            if (move !== pending || pending.launched || !checkAccess()) return@open
            if (!started || now() >= pending.until) return@open fail()
            pending.launched = true
            if (!players.resumes(offer)) cancel()
        }
    }

    private fun observeMove(sessions: List<Playback>, at: Long) {
        val pending = move ?: return
        val offer = pending.selected ?: return
        val goal = offer.positionMs ?: return
        if (!pending.launched || pending.waitingUntil != null) return
        val running = sessions.filter { it.state == PlayerState.PLAYING }
        if (running.size > 1) return fail()
        val active = running.singleOrNull()
        if (active == null || active.track == null || active.speed <= 0f) {
            pending.firstPlaying = null
            return
        }
        if (!players.matchesDestination(active.token) || !offer.track.playsAs(active.track)) return fail()
        val position = active.positionMs ?: return
        val first = pending.firstPlaying
        if (first == null) {
            pending.seekUntil?.let { if (at >= it) return fail() }
            if (abs(position - goal) > POSITION_TOLERANCE_MS) {
                if (pending.seekUntil != null) return
                if (!active.canSeek || active.track.durationMs == null) return fail()
                pending.seekUntil = at + 5_000L
                val sought = players.seek(active, goal) { move === pending && permitted() && now() < pending.until }
                if (!sought) fail()
                return
            }
            pending.firstPlaying = active
            pending.playingAt = at
            return
        }
        if (!first.continues(active, at - pending.playingAt)) return fail()
        if (at - pending.playingAt < PLAYING_MS || position <= checkNotNull(first.positionMs)) return
        if (!checkAccess()) return
        if (now() >= pending.until) return fail()
        dismissed = offer.reference
        if (saved?.offer?.reference == dismissed) remember(null)
        val nonce = pending.grant ?: return cancel()
        pending.waitingUntil = at + ACK_MS
        send(pending.peer, Packet.Confirm(pending.id, nonce))
    }

    private fun confirm(peer: String, packet: Packet.Confirm) {
        val permit = grant ?: return
        if (permit.peer != peer || permit.id != packet.id || permit.nonce != packet.grant) return
        grant = null
        val source = local ?: return
        val current = players.sessions()?.singleOrNull { it.state != PlayerState.STOPPED }
        if (source !== local || now() >= permit.until || source.offer.reference != permit.reference ||
            current == null || !current.canStop || !source.last.continues(current, now() - source.at)
        ) {
            send(peer, Packet.Result(packet.id, false))
            return
        }
        stopping = Stopping(permit, current.token, now() + ACK_MS)
        val sent = players.stop(current) {
            source === local && stopping?.grant === permit && permitted() && now() < permit.until
        }
        if (!sent) {
            stopping = null
            send(peer, Packet.Result(packet.id, false))
        }
    }

    private fun observeStop(sessions: List<Playback>, at: Long) {
        val request = stopping ?: return
        val current = sessions.firstOrNull { it.token == request.token }
        val stopped = current == null || current.state == PlayerState.STOPPED
        if (!stopped && at < request.until) return
        stopping = null
        send(request.grant.peer, Packet.Result(request.grant.id, stopped))
    }

    private fun fail() {
        val pending = move ?: return
        message(
            if (pending.waitingUntil != null) "Playback may still be running in ${pending.room}."
            else "Couldn’t confirm playback here. Check ${pending.room}.",
        )
        cancel()
    }

    private fun cancel() {
        val pending = move ?: return
        move = null
        players.cancelOpen()
        if (pending.grant != null && pending.waitingUntil == null && pending.peer in peers) {
            send(pending.peer, Packet.Cancel(pending.id))
        }
    }
}
