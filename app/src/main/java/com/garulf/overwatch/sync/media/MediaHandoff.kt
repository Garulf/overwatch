package com.garulf.overwatch.sync.media

import android.content.Context
import android.os.SystemClock
import com.garulf.overwatch.plex.PlexAccount
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.plex.player.BuiltInPlayer
import com.garulf.overwatch.sync.ProtectedFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val MAX_FRAME_CHARS = 8_192

internal class MediaHandoff(
    context: Context,
    private val scope: CoroutineScope,
    canControl: (String) -> Boolean = { true },
    builtIn: BuiltInPlayer,
    builtInTarget: () -> Boolean,
    send: (peer: String, payload: String) -> Unit,
) {
    private val app = context.applicationContext
    private val store = ProtectedFile(app, "bookmarks")
    private val bookmarks = mutableMapOf<String, Bookmark>()
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val main = Dispatchers.Main.immediate
    private var ticker: Job? = null
    private var observing = false
    private var plexWatch: Job? = null
    private var accounts: StateFlow<PlexAccount?>? = null
    private var starting = true
    private val forgotten = mutableSetOf<String>()
    private var authorized: Set<String>? = null
    private val touched = mutableSetOf<String>()
    private val players by lazy { AndroidPlayers(app, canControl, builtIn, builtInTarget) }
    private val notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = notices.asSharedFlow()

    private val engine by lazy {
        TransferEngine(
            players,
            SystemClock::elapsedRealtime,
            { peer, packet -> send(peer, Json.encodeToString<Packet>(packet)) },
            { notices.tryEmit(it) },
            ::save,
        )
    }
    val card get() = engine.card

    init {
        scope.launch(main) {
            players.refresh = engine::tick
            players.interrupted = engine::interrupted
            val initial = withContext(io) {
                runCatching { store.read()?.let { Json.decodeFromString<Map<String, Bookmark>>(it) } }.getOrNull()
            }
            initial.orEmpty().forEach { (person, bookmark) ->
                if (person !in touched && bookmark.peer !in forgotten && bookmark.offer.valid() && authorized?.contains(bookmark.peer) != false) {
                    bookmarks[person] = bookmark
                    engine.restore(person, bookmark)
                }
            }
            starting = false
            if (forgotten.isNotEmpty() || touched.isNotEmpty()) persist()
            forgotten.clear()
            touched.clear()
        }
    }

    private fun persist() {
        val snapshot = bookmarks.toMap()
        scope.launch(io) {
            runCatching { store.write(Json.encodeToString(snapshot)) }
        }
    }

    private fun save(person: String, bookmark: Bookmark?) {
        if (bookmark == null) bookmarks.remove(person) else bookmarks[person] = bookmark
        if (starting) touched += person else persist()
    }

    fun setPlex(account: StateFlow<PlexAccount?>, sessions: suspend () -> List<PlexSession>?) {
        scope.launch(main) {
            players.plex?.reset()
            players.plex = PlexPlayback(scope, account, sessions)
            accounts = account
            plexWatch?.cancel()
            watchAccount()
        }
    }

    private fun watchAccount() {
        val account = accounts ?: return
        if (!observing) {
            plexWatch?.cancel()
        } else if (plexWatch?.isActive != true) {
            plexWatch = scope.launch(main) {
                account.collect {
                    players.plex?.reset()
                    engine.tick()
                }
            }
        }
    }

    fun update(viewer: String?, peers: Map<String, String>, access: Boolean, allowed: Set<String>? = null) {
        scope.launch(main) {
            if (allowed != null && authorized != allowed) {
                authorized = allowed
                bookmarks.values.map { it.peer }.filterNot { it in allowed }.forEach(::forget)
            }
            observing = viewer != null && peers.isNotEmpty()
            if (players.viewer != viewer) players.plex?.reset()
            players.viewer = viewer
            players.external = access
            val external = access && observing
            if (external) players.listen(true)
            engine.update(viewer, peers.toMap(), true)
            watchAccount()
            if (!external) players.listen(false)
            if (viewer != null) bookmarks[viewer]?.let { engine.restore(viewer, it) }
            if (observing) runTicker() else if (!engine.busy) ticker?.cancel()
        }
    }

    private fun runTicker(immediate: Boolean = false) {
        if (!immediate && ticker?.isActive == true) return
        ticker?.cancel()
        ticker = scope.launch(main) {
            while (isActive && (observing || engine.busy)) {
                delay(if (engine.busy) 500L else 5_000L)
                engine.tick()
            }
        }
    }

    fun incoming(peer: String, payload: String) {
        if (payload.length > MAX_FRAME_CHARS) return
        scope.launch(main) {
            val packet = runCatching { Json.decodeFromString<Packet>(payload) }.getOrNull() ?: return@launch
            engine.receive(peer, packet)
        }
    }

    fun park(person: String, peer: String, room: String, payload: String) {
        if (payload.length > MAX_FRAME_CHARS) return
        scope.launch(main) {
            val update = runCatching { Json.decodeFromString<Packet>(payload) }.getOrNull() as? Packet.Update ?: return@launch
            val previous = bookmarks[person]
            val next = parkedBookmark(previous, peer, room, update)
            if (next != previous) save(person, next)
        }
    }

    fun resume(card: ResumeCard) {
        scope.launch(main) {
            engine.resume(card)
            if (engine.busy) runTicker(immediate = true)
        }
    }

    fun forget(peer: String) {
        scope.launch(main) {
            engine.forget(peer)
            val removed = bookmarks.entries.removeAll { it.value.peer == peer }
            if (starting) forgotten += peer else if (removed) persist()
        }
    }
}
