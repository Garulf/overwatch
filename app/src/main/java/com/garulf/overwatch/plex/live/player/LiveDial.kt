package com.garulf.overwatch.plex.live.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveState
import com.garulf.overwatch.plex.live.LiveStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val CHANNEL_WAIT_MS = 400L

/** The pauses before each new try of a channel that played, and of one that never did. */
internal val RECOVERY_WAITS_MS = listOf(1_000L, 2_000L, 5_000L, 10_000L, 15_000L, 30_000L, 30_000L, 30_000L)
internal val OPENING_WAITS_MS = listOf(1_000L, 3_000L)

/** Where a tuned stream ends up. */
internal interface LiveScreen {
    fun play(channel: LiveChannel, stream: LiveStream)
    fun clear()
}

/**
 * Changes channels. Only the channel it comes to rest on is tuned, and the stream before it has always been given
 * back by then.
 */
internal class LiveDial(
    private val turn: LiveTurn,
    private val scope: CoroutineScope,
    private val releases: LiveReleases,
    private val screen: LiveScreen,
    private val tune: suspend (LiveChannel) -> LiveStream,
) {
    var channel by mutableStateOf(turn.channel)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    /** True from when a broken channel is tuned again until it plays. */
    var recovering by mutableStateOf(false)
        private set
    var channels = turn.list.channels
        private set
    private var hasPlayed = false
    private var tries = 0
    private var tuned: LiveChannel? = null
    private var stream: LiveStream? = null
    private var changing: Job? = null
    private var releasing: Job? = null
    private var reporting: Job? = null
    private var closed = false

    fun start(waitMs: Long = 0) = change(waitMs)

    fun step(by: Int) {
        if (channels.isEmpty()) return
        channel = channels[(channels.indexOf(channel) + by).mod(channels.size)]
        change(CHANNEL_WAIT_MS)
    }

    /** Goes straight to [wanted], and changes channels [among] these from then on. */
    fun tune(wanted: LiveChannel, among: List<LiveChannel>) {
        channels = among
        if (wanted == channel && failure == null) return
        channel = wanted
        change(waitMs = 0)
    }

    fun failed(reason: String) {
        if (closed) return
        letGo()
        recovering = false
        failure = reason
    }

    /** The stream broke, so the channel is tuned anew. Each try waits longer, and the last one fails with [reason]. */
    fun recover(reason: String) {
        if (closed || tuned == null) return
        val changingAway = tuned != channel
        letGo()
        if (!changingAway) tryAgain(reason)
    }

    fun played() {
        hasPlayed = true
        recovering = false
    }

    /** The channel has played well for a while, so the next break starts with quick tries again. */
    fun steady() {
        tries = 0
    }

    fun report(state: LiveState) {
        val playing = stream ?: return
        if (reporting?.isActive == true) return
        reporting = scope.launch { playing.report(state) }
    }

    fun close() {
        if (closed) return
        closed = true
        changing?.cancel()
        turn.takeOpening()?.giveBack()
        letGo()
    }

    /** Stops like [close], but the stream isn't given back because something else goes on with it. */
    fun leave() {
        if (closed) return
        closed = true
        changing?.cancel()
        forget()
    }

    private fun change(waitMs: Long) {
        if (closed) return
        failure = null
        recovering = false
        tuneAfter(waitMs) {
            hasPlayed = false
            tries = 0
        }
    }

    private fun tryAgain(reason: String) {
        val waitMs = (if (hasPlayed) RECOVERY_WAITS_MS else OPENING_WAITS_MS).getOrNull(tries)
        if (waitMs == null) return failed(reason)
        tries++
        recovering = true
        tuneAfter(waitMs)
    }

    private fun tuneAfter(waitMs: Long, begin: () -> Unit = {}) {
        changing?.cancel()
        val wanted = channel
        changing = scope.launch {
            delay(waitMs)
            if (wanted == tuned) return@launch
            begin()
            letGo()
            releasing?.join()
            try {
                val found = open(wanted)
                stream = found
                tuned = wanted
                turn.channel = wanted
                failure = null
                screen.play(wanted, found)
            } catch (problem: LiveFailure) {
                if (recovering) tryAgain(problem.reason) else failure = problem.reason
            }
        }
    }

    /** Goes on with what was begun before this player opened, if it is the same channel. */
    private suspend fun open(wanted: LiveChannel): LiveStream {
        val begun = turn.takeOpening() ?: return tune(wanted)
        if (begun.channel != wanted) {
            begun.giveBack()
            return tune(wanted)
        }
        return try {
            begun.stream()
        } catch (stop: CancellationException) {
            begun.giveBack()
            throw stop
        }
    }

    private fun forget(): LiveStream? {
        tuned = null
        val old = stream ?: return null
        stream = null
        // A report that arrives after the stop could take the tuner again.
        reporting?.cancel()
        screen.clear()
        return old
    }

    private fun letGo() {
        val old = forget() ?: return
        releasing = releases.add { withTimeoutOrNull(RELEASE_LIMIT_MS) { old.release() } }
    }
}
