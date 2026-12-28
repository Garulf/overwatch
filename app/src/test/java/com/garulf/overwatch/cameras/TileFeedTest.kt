package com.garulf.overwatch.cameras

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TileFeedTest {
    private class FakeVideo(private val scope: TestScope) : VideoFeed {
        val starts = mutableListOf<Long>()
        var running = 0
        lateinit var frame: () -> Unit
        lateinit var end: CompletableDeferred<VideoEnd>

        override suspend fun play(onFrame: () -> Unit): VideoEnd {
            starts += scope.currentTime
            frame = onFrame
            end = CompletableDeferred()
            running++
            try {
                return end.await()
            } finally {
                running--
            }
        }
    }

    private class Setup(private val scope: TestScope, keepTrying: Boolean = false, turns: Mutex = Mutex()) {
        val video = FakeVideo(scope)
        var picture: String? = "still"
        var stills = 0
        val feed = TileFeed(video, { stills++; picture }, { scope.currentTime }, turns, keepTrying)
        val state get() = feed.state.value
        fun start(): Job = scope.backgroundScope.launch { feed.run() }.also { scope.runCurrent() }
    }

    @Test
    fun stillsShowUntilTheFirstFrameAndThenStop() = runTest {
        val tile = Setup(this)
        tile.start()
        assertEquals("still", tile.state.picture)
        assertFalse(tile.state.live)
        tile.video.frame()
        runCurrent()
        assertTrue(tile.state.live)
        assertNull(tile.state.picture)
        val before = tile.stills
        advanceTimeBy(20_000)
        assertEquals(before, tile.stills)
        assertEquals(1, tile.video.starts.size)
    }

    @Test
    fun failedVideoFallsBackAndTriesAgainWithGrowingPauses() = runTest {
        val tile = Setup(this)
        tile.start()
        for (pause in listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L)) {
            val starts = tile.video.starts.size
            tile.video.end.complete(VideoEnd.FAILED)
            advanceTimeBy(pause - 1)
            assertEquals(starts, tile.video.starts.size)
            assertEquals("still", tile.state.picture)
            advanceTimeBy(2)
            assertEquals(starts + 1, tile.video.starts.size)
        }
        assertFalse(tile.state.live)
    }

    @Test
    fun aVideoWithoutPictureIsGivenUpAfterEightSeconds() = runTest {
        val tile = Setup(this)
        tile.start()
        advanceTimeBy(7_999)
        assertEquals(1, tile.video.running)
        advanceTimeBy(2)
        assertEquals(0, tile.video.running)
        assertEquals("still", tile.state.picture)
    }

    @Test
    fun aTileWithoutDecoderStaysOnStillsButFullScreenKeepsTrying() = runTest {
        val tile = Setup(this)
        val full = Setup(this, keepTrying = true)
        tile.start()
        full.start()
        tile.video.end.complete(VideoEnd.NO_DECODER)
        full.video.end.complete(VideoEnd.NO_DECODER)
        advanceTimeBy(120_000)
        assertEquals(1, tile.video.starts.size)
        assertTrue(full.video.starts.size > 1)
        assertTrue(tile.stills > 100)
    }

    @Test
    fun aCameraWithoutPicturesIsOfflineAtOnce() = runTest {
        val tile = Setup(this)
        tile.picture = null
        tile.start()
        assertTrue(tile.state.offline)
        tile.picture = "back"
        advanceTimeBy(1_001)
        assertFalse(tile.state.offline)
        assertEquals("back", tile.state.picture)
    }

    @Test
    fun aLostPictureAgesForHalfAMinuteBeforeOffline() = runTest {
        val tile = Setup(this)
        tile.start()
        tile.video.end.complete(VideoEnd.NO_DECODER)
        advanceTimeBy(5_001)
        val seenAt = tile.state.pictureAt
        tile.picture = null
        advanceTimeBy(20_000)
        assertTrue(tile.state.stale)
        assertFalse(tile.state.offline)
        assertEquals("still", tile.state.picture)
        assertEquals(seenAt, tile.state.pictureAt)
        advanceTimeBy(12_000)
        assertTrue(tile.state.offline)
    }

    @Test
    fun tilesStartOneAfterTheOther() = runTest {
        val turns = Mutex()
        val first = Setup(this, turns = turns)
        val second = Setup(this, turns = turns)
        val third = Setup(this, turns = turns)
        listOf(first, second, third).forEach { it.start() }
        assertEquals(listOf(1, 0, 0), listOf(first, second, third).map { it.video.starts.size })
        first.video.frame()
        runCurrent()
        assertEquals(listOf(1, 1, 0), listOf(first, second, third).map { it.video.starts.size })
        advanceTimeBy(3_001)
        assertEquals(1, third.video.starts.size)
        assertTrue(first.state.live)
    }

    @Test
    fun stoppingClosesTheVideoAndForgetsThePicture() = runTest {
        val turns = Mutex()
        val tile = Setup(this, turns = turns)
        val job = tile.start()
        job.cancel()
        runCurrent()
        assertEquals(0, tile.video.running)
        assertEquals(TileState<String>(), tile.state)
        assertFalse(turns.isLocked)
    }

    @Test
    fun aLiveVideoThatEndsReturnsToFreshStills() = runTest {
        val tile = Setup(this)
        tile.start()
        tile.video.frame()
        runCurrent()
        tile.picture = "newer"
        tile.video.end.complete(VideoEnd.FAILED)
        runCurrent()
        assertFalse(tile.state.live)
        assertEquals("newer", tile.state.picture)
        advanceTimeBy(2_001)
        assertEquals(2, tile.video.starts.size)
    }

    @Test
    fun aHangingStillNeverHoldsUpTheVideo() = runTest {
        val video = FakeVideo(this)
        val feed = TileFeed<String>(video, { awaitCancellation() }, { currentTime }, Mutex())
        backgroundScope.launch { feed.run() }
        runCurrent()
        video.frame()
        runCurrent()
        assertTrue(feed.state.value.live)
    }
}
