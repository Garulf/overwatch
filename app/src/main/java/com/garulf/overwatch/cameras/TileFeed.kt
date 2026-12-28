package com.garulf.overwatch.cameras

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

private const val STILL_EVERY_MS = 1_000L
private const val STILL_REST_MS = 250L
private const val OFFLINE_MS = 30_000L
private const val FRAME_MS = 8_000L
private const val TURN_MS = 3_000L
private const val FIRST_PAUSE_MS = 2_000L
private const val LONGEST_PAUSE_MS = 60_000L

internal data class TileState<T>(
    val live: Boolean = false,
    val picture: T? = null,
    val pictureAt: Long = 0,
    val stale: Boolean = false,
    val offline: Boolean = false,
)

internal class TileFeed<T : Any>(
    private val video: VideoFeed,
    private val still: suspend () -> T?,
    private val clock: () -> Long,
    private val turns: Mutex,
    private val keepTryingDecoder: Boolean = false,
) {
    private val mutable = MutableStateFlow(TileState<T>())
    val state = mutable.asStateFlow()

    suspend fun run() {
        try {
            coroutineScope {
                launch { mutable.map { it.live }.distinctUntilChanged().collectLatest { live -> if (!live) showStills() } }
                launch { keepPlaying() }
            }
        } finally {
            mutable.value = TileState()
        }
    }

    private suspend fun showStills() {
        var goodAt = clock()
        while (true) {
            val asked = clock()
            val picture = still()
            val now = clock()
            if (picture != null) {
                goodAt = now
                mutable.update { it.copy(picture = picture, pictureAt = now, stale = false, offline = false) }
            } else {
                mutable.update { it.copy(stale = true, offline = it.picture == null || now - goodAt >= OFFLINE_MS) }
            }
            delay((asked + STILL_EVERY_MS - clock()).coerceAtLeast(STILL_REST_MS))
        }
    }

    private suspend fun keepPlaying() {
        var pause = FIRST_PAUSE_MS
        while (true) {
            var played = false
            val end = playOnce { played = true }
            if (end == VideoEnd.NO_DECODER && !keepTryingDecoder) return
            if (played) pause = FIRST_PAUSE_MS
            delay(pause)
            pause = (pause * 2).coerceAtMost(LONGEST_PAUSE_MS)
        }
    }

    private suspend fun playOnce(onLive: () -> Unit): VideoEnd = coroutineScope {
        val turn = Turn()
        turns.lock()
        try {
            val shown = CompletableDeferred<Unit>()
            val playing = async { video.play { shown.complete(Unit) } }
            if (!settled(TURN_MS, shown, playing)) {
                turn.end()
                settled(FRAME_MS - TURN_MS, shown, playing)
            }
            turn.end()
            if (!playing.isCompleted && !shown.isCompleted) {
                playing.cancelAndJoin()
                return@coroutineScope VideoEnd.FAILED
            }
            if (shown.isCompleted) {
                onLive()
                mutable.update { TileState(live = !playing.isCompleted) }
            }
            playing.await()
        } finally {
            turn.end()
            mutable.update { it.copy(live = false) }
        }
    }

    private suspend fun settled(limitMs: Long, shown: Deferred<Unit>, playing: Deferred<VideoEnd>) = withTimeoutOrNull(limitMs) {
        select {
            shown.onAwait { true }
            playing.onAwait { true }
        }
    } ?: false

    private inner class Turn {
        private var held = true

        fun end() {
            if (held) turns.unlock()
            held = false
        }
    }
}
