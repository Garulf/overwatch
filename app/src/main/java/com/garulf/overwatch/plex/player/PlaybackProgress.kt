package com.garulf.overwatch.plex.player

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class PlaybackSync(private val scope: CoroutineScope) {
    private var lastReport: Job? = null

    suspend fun awaitStop() {
        lastReport?.join()
    }

    fun start(send: suspend (String, Long, Long) -> Unit): PlaybackProgress {
        val previous = lastReport
        return PlaybackProgress(scope, { previous?.join() }, send) { lastReport = it }
    }
}

private data class Update(val state: String, val time: Long, val duration: Long)

internal class PlaybackProgress(
    scope: CoroutineScope,
    awaitPrevious: suspend () -> Unit,
    send: suspend (String, Long, Long) -> Unit,
    private val registerStop: (Job) -> Unit,
) {
    private val updates = Channel<Update>(Channel.CONFLATED)
    private val worker = scope.launch {
        awaitPrevious()
        for (update in updates) {
            try {
                withTimeoutOrNull(3500L) { send(update.state, update.time, update.duration) }
            } catch (_: IOException) {
                // A later heartbeat can still save the position.
            }
        }
    }

    fun report(state: String, time: Long, duration: Long) {
        updates.trySend(Update(state, time, duration))
    }

    fun stop(time: Long, duration: Long) {
        report("stopped", time, duration)
        updates.close()
        registerStop(worker)
    }
}
