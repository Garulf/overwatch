package com.garulf.overwatch.plex.live.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val CHANNEL_WAIT_MS = 400L
private const val RELEASE_LIMIT_MS = 5_000L

/** Where a tuned stream ends up. */
internal interface LiveScreen {
    fun play(channel: LiveChannel, stream: LiveStream)
    fun clear()
}

/**
 * Changes channels. Only the channel it comes to rest on is tuned, and the stream before it has always been given
 * back by then. [releases] has to outlive the player, because closing it gives a stream back too.
 */
internal class LiveDial(
    private val turn: LiveTurn,
    private val scope: CoroutineScope,
    private val releases: CoroutineScope,
    private val screen: LiveScreen,
    private val tune: suspend (LiveChannel) -> LiveStream,
) {
    var channel by mutableStateOf(turn.channel)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    private var tuned: LiveChannel? = null
    private var stream: LiveStream? = null
    private var changing: Job? = null
    private var releasing: Job? = null
    private var closed = false

    fun start() = change(waitMs = 0)

    fun step(by: Int) {
        if (turn.channels.isEmpty()) return
        channel = turn.channels[(turn.channels.indexOf(channel) + by).mod(turn.channels.size)]
        change(CHANNEL_WAIT_MS)
    }

    fun failed(reason: String) {
        if (closed) return
        letGo()
        failure = reason
    }

    fun close() {
        if (closed) return
        closed = true
        changing?.cancel()
        letGo()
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
                val found = tune(wanted)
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

    private fun letGo() {
        tuned = null
        val old = stream ?: return
        stream = null
        screen.clear()
        releasing = releases.launch { withTimeoutOrNull(RELEASE_LIMIT_MS) { old.release() } }
    }
}
