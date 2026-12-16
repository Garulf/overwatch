package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.watchUrl
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePlaybackMonitorTest {
    private val video = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Channel", "Title", 1L)

    @Test
    fun contradictoryOrUnrecognizedIdsDoNotFallBackToTitle() {
        assertNull(suppliedVideoId(null, null))
        assertEquals(video.videoId, suppliedVideoId(null, watchUrl(video.videoId)))
        assertEquals(video.videoId, suppliedVideoId(video.videoId, watchUrl(video.videoId)))
        assertEquals("", suppliedVideoId(video.videoId, watchUrl("v0000000002")))
        assertEquals("", suppliedVideoId(null, "https://example.org/watch?v=v0000000001"))
    }

    private fun TestScope.session(token: String = "original", playing: Boolean = true) = ObservedSession(
        token,
        PlaybackSample(
            title = video.title,
            artist = video.channelTitle,
            positionMs = if (playing) testScheduler.currentTime else 3_000L,
            durationMs = 600_000L,
            playing = playing,
            paused = !playing,
            lastUpdateElapsedMs = testScheduler.currentTime,
        ),
    )

    private suspend fun TestScope.observe(
        active: () -> Boolean = { true },
        sessions: () -> List<ObservedSession>?,
    ): List<HistoryEntry> {
        val records = mutableListOf<HistoryEntry>()
        followYouTubePlayback(
            video,
            launchedAtElapsedMs = testScheduler.currentTime,
            active = active,
            sessions = sessions,
            elapsed = { testScheduler.currentTime },
            now = { 1_800_000_000_000L + testScheduler.currentTime },
            record = { records += it },
        )
        return records
    }

    @Test
    fun onlyFreshPlayableTransitionsStartDiscoveryAndResumingRetriesTheSameVideo() = runTest {
        val item = session()
        val fresh = item.copy(sample = item.sample.copy(lastUpdateElapsedMs = 20L))
        val paused = fresh.copy(sample = fresh.sample.copy(playing = false, paused = true))
        val next = fresh.copy(sample = fresh.sample.copy(title = "Next"))
        val changes = flowOf(
            item.copy(sample = item.sample.copy(lastUpdateElapsedMs = 5L)),
            fresh.copy(sample = fresh.sample.copy(positionMs = -1)),
            fresh,
            fresh.copy(sample = fresh.sample.copy(positionMs = 1_000)),
            paused, fresh, next,
            next.copy(sample = next.sample.copy(ad = true)),
            next,
        ).playbackChanges(10L).toList()
        assertEquals(listOf(null, fresh, paused, fresh, next, null, next), changes)
    }

    @Test
    fun identifiesProgressAfterStartupAndStopsAtSessionReplacement() = runTest {
        var reads = 0
        val records = observe {
            when (++reads) {
                1 -> emptyList()
                2, 3 -> listOf(session())
                else -> listOf(session(token = "replacement"))
            }
        }
        assertEquals(4, reads)
        assertEquals(5_000L, records.single().positionMs)
    }

    @Test
    fun optOutOrProfileSwitchDuringReadStopsBeforeWriting() = runTest {
        var reads = 0
        val records = observe(active = { reads < 2 }) {
            reads++
            listOf(session())
        }
        assertEquals(2, reads)
        assertTrue(records.isEmpty())
    }

    @Test
    fun stopsOnAmbiguousPlaybackOrLostNotificationAccess() = runTest {
        var reads = 0
        val ambiguous = observe {
            reads++
            listOf(session(), session("another"))
        }
        val denied = observe {
            reads++
            null
        }
        assertTrue(ambiguous.isEmpty())
        assertTrue(denied.isEmpty())
        assertEquals(2, reads)
    }

    @Test
    fun flaggedAdEndsTrackingAfterConfirmation() = runTest {
        var reads = 0
        val records = observe {
            val item = session()
            val ad = ++reads >= 3
            listOf(item.copy(sample = item.sample.copy(ad = ad)))
        }
        assertEquals(3, reads)
        assertEquals(3_000L, records.single().positionMs)
    }

    @Test
    fun unopenedVideoAndLongPauseDoNotPollForever() = runTest {
        assertTrue(observe { emptyList() }.isEmpty())
        assertTrue(testScheduler.currentTime in 90_000L..92_000L)
        val started = testScheduler.currentTime
        var reads = 0
        val records = observe {
            reads++
            listOf(session(playing = reads <= 2))
        }
        assertTrue(records.isNotEmpty())
        assertTrue(testScheduler.currentTime - started <= 315_000L)
    }
}
