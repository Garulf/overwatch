package com.garulf.overwatch.plex.player

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackProgressTest {
    @Test
    fun aSlowServerGetsOnlyTheLatestPendingPositionAndTheFinalStop() = runTest {
        val sync = PlaybackSync(this)
        val ready = CompletableDeferred<Unit>()
        val finishPause = CompletableDeferred<Unit>()
        val sent = mutableListOf<Triple<String, Long, Long>>()
        val progress = sync.start { state, position, duration ->
            sent += Triple(state, position, duration)
            ready.await()
            if (state == "paused") finishPause.await()
        }
        progress.report("playing", 1000, 120_000)
        runCurrent()
        progress.report("playing", 2000, 120_000)
        progress.report("playing", 3000, 120_000)
        progress.report("paused", 40_000, 120_000)
        runCurrent()
        assertEquals(1, sent.size)
        ready.complete(Unit)
        runCurrent()

        progress.report("playing", 41_000, 120_000)
        progress.stop(42_000, 120_000)
        progress.report("playing", 43_000, 120_000)
        finishPause.complete(Unit)
        sync.awaitStop()
        assertEquals(
            listOf(
                Triple("playing", 1000L, 120_000L),
                Triple("paused", 40_000L, 120_000L),
                Triple("stopped", 42_000L, 120_000L),
            ),
            sent,
        )
    }

    @Test
    fun theNextEpisodeAndPageRefreshWaitForThePreviousStopToFinish() = runTest {
        val sync = PlaybackSync(this)
        val finish = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val first = sync.start { state, _, _ ->
            finish.await()
            events += "first $state"
        }
        first.stop(60_000, 60_000)
        val next = sync.start { state, _, _ -> events += "next $state" }
        next.report("playing", 0, 80_000)
        launch {
            sync.awaitStop()
            events += "refresh"
        }
        runCurrent()
        assertEquals(emptyList<String>(), events)

        finish.complete(Unit)
        runCurrent()
        assertEquals("first stopped", events.first())
        assertEquals(setOf("refresh", "next playing"), events.drop(1).toSet())
        next.stop(5000, 80_000)
        sync.awaitStop()
        assertEquals("next stopped", events.last())
    }

    @Test
    fun aFailedHeartbeatDoesNotLoseTheNextPositionOrStop() = runTest {
        val sync = PlaybackSync(this)
        val sent = mutableListOf<Pair<String, Long>>()
        val progress = sync.start { state, position, _ ->
            if (position == 1000L) throw IOException("offline")
            sent += state to position
        }
        progress.report("playing", 1000, 40_000)
        runCurrent()
        progress.report("playing", 2000, 40_000)
        runCurrent()
        progress.stop(2500, 40_000)
        sync.awaitStop()
        assertEquals(listOf("playing" to 2000L, "stopped" to 2500L), sent)
    }

    @Test
    fun aHungHeartbeatTimesOutSoTheStopCanStillReachPlex() = runTest {
        val sync = PlaybackSync(this)
        val attempts = mutableListOf<String>()
        val progress = sync.start { state, _, _ ->
            attempts += state
            if (state == "playing") awaitCancellation()
        }
        progress.report("playing", 1000, 40_000)
        runCurrent()
        progress.stop(2000, 40_000)
        sync.awaitStop()
        assertEquals(listOf("playing", "stopped"), attempts)
    }
}
