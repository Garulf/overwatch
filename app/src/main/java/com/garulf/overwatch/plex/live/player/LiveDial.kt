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
    var channels = turn.list.channels
        private set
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
        failure = reason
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
        changing?.cancel()
        failure = null
        val wanted = channel
        changing = scope.launch {
            delay(waitMs)
            if (wanted == tuned) return@launch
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
                failure = problem.reason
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
