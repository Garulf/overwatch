package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDiscoveryTest {
    private val video = YouTubeVideo("abc-d_12345", ChannelId("UC0000000000000000000001"), "The Channel", "A video", 0L, 60_000)
    private val playing = PlaybackSample("  A  video ", "The  Channel ", 1_000, 60_000, playing = true)
    private val first = ObservedSession("session", playing)
    private val moving = first.copy(sample = playing.copy(positionMs = 3_000))

    private suspend fun discover(
        start: ObservedSession = first,
        enabled: Boolean = true,
        current: () -> ObservedSession? = { moving },
        local: suspend () -> List<YouTubeVideo> = { emptyList() },
        lookup: suspend (String, String) -> List<YouTubeVideo> = { _, _ -> error("Unexpected search") },
    ) = discoverVideo(start, enabled, current, local, lookup)

    @Test
    fun sessionIdBypassesBothCataloguesIncludingWhenTheIdIsInvalid() = runTest {
        val local: suspend () -> List<YouTubeVideo> = { error("Unexpected catalogue read") }
        val identified = first.copy(sample = playing.copy(videoId = video.videoId))
        assertEquals(video.copy(channelId = ChannelId("")), discover(identified, local = local))
        assertNull(discover(first.copy(sample = playing.copy(videoId = "")), local = local))
    }

    @Test
    fun localMatchWinsEvenWhenSearchIsEnabled() = runTest {
        val upload = video.copy(durationMs = null)
        val preview = video.copy(channelId = ChannelId(""), channelTitle = null)
        assertEquals(video, discover(local = { listOf(upload, preview) }))
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun missingLocalDataNeverOverridesOptOutOrMissingChannel() = runTest {
        assertNull(discover(enabled = false))
        assertNull(discover(enabled = false, local = { throw IOException() }))
        val unnamed = first.copy(sample = playing.copy(artist = " "))
        assertNull(discover(unnamed, current = { moving.copy(sample = moving.sample.copy(artist = " ")) }))
    }

    @Test
    fun lateLocalMatchNeedsNoLookupOrSignIn() = runTest {
        for (enabled in listOf(false, true)) {
            var reads = 0
            val result = discover(enabled = enabled, local = {
                if (++reads == 1) emptyList() else listOf(video)
            })
            assertEquals(video, result)
            assertEquals(2, reads)
        }
    }

    @Test
    fun slowStartAndPositionResetWaitForRealProgressBeforeSearchingOnce() = runTest {
        var reads = 0
        var searches = 0
        val result = discover(
            current = {
                when (testScheduler.currentTime) {
                    2_000L -> first
                    4_000L -> first.copy(sample = playing.copy(positionMs = 0))
                    else -> moving
                }
            },
            local = {
                reads++
                emptyList()
            },
        ) { _, _ ->
            searches++
            assertEquals(6_000L, testScheduler.currentTime)
            listOf(video)
        }
        assertEquals(video, result)
        assertEquals(2, reads)
        assertEquals(1, searches)
    }

    @Test
    fun staticPlayerOrSingleSeekNeverTriggersAnotherReadOrLookup() = runTest {
        for (stationary in listOf(first, first.copy(sample = playing.copy(positionMs = 55_000)))) {
            val start = testScheduler.currentTime
            var reads = 0
            val result = discover(current = { stationary }, local = {
                reads++
                emptyList()
            })
            assertNull(result)
            assertEquals(1, reads)
            assertEquals(10_000L, testScheduler.currentTime - start)
        }
    }

    @Test
    fun lossOfAccessOrSessionChangeDuringTheSecondReadDiscardsTheMatch() = runTest {
        for (changed in listOf(null, moving.copy(token = "other"), moving.copy(sample = moving.sample.copy(ad = true)))) {
            var visible: ObservedSession? = moving
            var reads = 0
            val result = discover(current = { visible }, local = {
                if (++reads == 1) emptyList() else {
                    visible = changed
                    listOf(video)
                }
            })
            assertNull(result)
            assertEquals(2, reads)
        }
    }

    @Test
    fun aLaterCatalogueCannotEraseAnEarlierAmbiguity() = runTest {
        val duplicate = video.copy(videoId = "12345678901")
        var reads = 0
        val result = discover(enabled = false, local = {
            if (++reads == 1) listOf(video, duplicate) else listOf(video)
        })
        assertNull(result)
        assertEquals(2, reads)
    }

    @Test
    fun cancellationDuringTheLateReadDiscardsTheResult() = runTest {
        var reads = 0
        var result: YouTubeVideo? = null
        val job = launch {
            result = discover(local = {
                if (++reads == 1) emptyList() else {
                    cancel()
                    listOf(video)
                }
            })
        }
        job.join()
        assertTrue(job.isCancelled)
        assertNull(result)
        assertEquals(2, reads)
    }

    @Test
    fun pausedInvalidOrAdvertisingSessionsNeverReadTheCatalogue() = runTest {
        for (sample in listOf(
            playing.copy(playing = false, paused = true),
            playing.copy(ad = true),
            playing.copy(positionMs = -1),
            playing.copy(durationMs = 0),
            playing.copy(title = " "),
            playing.copy(title = "a".repeat(1_025)),
            playing.copy(artist = "a".repeat(513)),
        )) {
            assertNull(discover(first.copy(sample = sample), local = { error("Unexpected catalogue read") }))
        }
    }

    @Test
    fun searchRequiresTheSameItemStillPlayingAndMovingForward() = runTest {
        val next = moving.sample
        for (changed in listOf(
            null,
            first,
            moving.copy(token = "other"),
            moving.copy(sample = next.copy(title = "Other")),
            moving.copy(sample = next.copy(artist = "Other")),
            moving.copy(sample = next.copy(videoId = video.videoId)),
            moving.copy(sample = next.copy(durationMs = 90_000)),
            moving.copy(sample = next.copy(ad = true)),
            moving.copy(sample = next.copy(playing = false, paused = true)),
            moving.copy(sample = next.copy(positionMs = 500)),
            moving.copy(sample = next.copy(positionMs = 60_001)),
        )) {
            assertNull(discover(current = { changed }))
        }
    }

    @Test
    fun searchSendsNormalizedLabelsOnlyAfterAnotherSampleAndRechecksTheSession() = runTest {
        var reads = 0
        val result = discover(current = { moving.also { reads++ } }) { title, channel ->
            assertEquals(2_000L, testScheduler.currentTime)
            assertEquals(2, reads)
            assertEquals("A video", title)
            assertEquals("The Channel", channel)
            listOf(video.copy(channelTitle = "THE CHANNEL", durationMs = 59_000))
        }
        assertEquals(video, result)
        assertEquals(3, reads)
    }

    @Test
    fun accessLossOrAChangedItemDuringLookupDiscardsAnOtherwiseValidMatch() = runTest {
        for (changed in listOf(null, moving.copy(token = "other"), moving.copy(sample = moving.sample.copy(title = "Next")))) {
            var visible: ObservedSession? = moving
            val result = discover(current = { visible }) { _, _ ->
                visible = changed
                listOf(video)
            }
            assertNull(result)
        }
    }

    @Test
    fun cancellingInFlightDiscardsTheResultEvenWhenTheClientReturnsNormally() = runTest {
        var result: YouTubeVideo? = null
        val job = launch {
            result = discover { _, _ ->
                cancel()
                listOf(video)
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertNull(result)
    }

    @Test
    fun aSearchHitCannotOverrideATieOrContradictoryLocalData() = runTest {
        val second = video.copy(videoId = "12345678901")
        assertNull(discover(local = { listOf(video, second) }) { _, _ -> listOf(video) })
        assertNull(discover(local = { listOf(video.copy(durationMs = 80_000)) }) { _, _ -> listOf(video) })
    }

    @Test
    fun onlineResultsNeedOneIdMatchingTitleChannelAndDuration() = runTest {
        for (hits in listOf(
            listOf(video.copy(title = "Another video")),
            listOf(video.copy(channelTitle = null)),
            listOf(video.copy(channelTitle = "Another channel")),
            listOf(video.copy(durationMs = null)),
            listOf(video.copy(durationMs = 58_999)),
            listOf(video, video.copy(videoId = "12345678901")),
        )) {
            assertNull(discover { _, _ -> hits })
        }
        assertEquals(video, discover { _, _ -> listOf(video, video) })
    }

    @Test
    fun localIoFailureAllowsOptedInSearchAndFailedSearchCanBeRetried() = runTest {
        assertEquals(video, discover(local = { throw IOException() }) { _, _ -> listOf(video) })
        assertNull(discover { _, _ -> throw IOException() })
        assertEquals(video, discover { _, _ -> listOf(video) })
    }
}
