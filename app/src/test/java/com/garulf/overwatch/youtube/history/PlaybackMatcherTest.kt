package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMatcherTest {
    private val video = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Channel", "My video", 1)
    private val matcher = PlaybackMatcher(video, 1_000)
    private val playing = PlaybackSample(" My  video ", "channel", 2_000, 60_000, playing = true)

    @Test
    fun waitingForAPlayerOrAStillTimestampNeverCountsAsWatching() {
        assertNull(matcher.sample(playing.copy(playing = false, paused = true), 1_000, 10))
        assertNull(matcher.sample(playing, 2_000, 20))
        assertNull(matcher.sample(playing, 4_000, 40))
        assertFalse(matcher.confirmed)
        assertNull(matcher.sample(playing.copy(positionMs = 4_000), 91_000, 50))
        assertTrue(matcher.finished)
    }

    @Test
    fun recordsOnlyAdvancingPlaybackThenSavesPauseAndFinishesAtEnd() {
        assertNull(matcher.sample(playing, 2_000, 20))
        assertNull(matcher.sample(playing.copy(positionMs = 2_100), 2_100, 21))
        val entry = matcher.sample(playing.copy(positionMs = 4_000), 4_000, 40)
        assertEquals(HistoryEntry(video, 4_000, 60_000, 40), entry)
        assertTrue(matcher.confirmed)
        val paused = playing.copy(playing = false, paused = true, positionMs = 12_000)
        assertEquals(12_000L, matcher.sample(paused, 14_000, 140)?.positionMs)
        assertNull(matcher.sample(paused, 24_000, 240))
        assertEquals(59_800L, matcher.sample(playing.copy(positionMs = 59_800), 74_000, 740)?.positionMs)
        assertTrue(matcher.finished)
        assertNull(matcher.sample(playing, 84_000, 840))
    }

    @Test
    fun adsStalePositionsAndAmbiguousOrContradictoryMetadataAreIgnored() {
        for (bad in listOf(
            playing.copy(ad = true),
            playing.copy(lastUpdateElapsedMs = 999),
            playing.copy(title = "Other video"),
            playing.copy(artist = "Someone else"),
            playing.copy(artist = null),
            playing.copy(videoId = ""),
            playing.copy(videoId = "v0000000002"),
            playing.copy(durationMs = -1),
        )) {
            val pending = PlaybackMatcher(video, 1_000)
            assertNull(pending.sample(bad, 2_000, 20))
            assertNull(pending.sample(bad.copy(positionMs = 4_000), 4_000, 40))
            assertFalse(pending.confirmed)
        }
    }

    @Test
    fun exactIdCanIdentifyPlaybackWithoutArtistOrTitle() {
        val matched = playing.copy(title = null, artist = null, videoId = video.videoId)
        assertNull(matcher.sample(matched, 2_000, 20))
        assertEquals(video, matcher.sample(matched.copy(positionMs = 4_000), 4_000, 40)?.video)
    }

    @Test
    fun recommendationsWithoutAuthorNeedAnExactTitleAndCloseFullDuration() {
        val card = video.copy(channelId = ChannelId(""), channelTitle = null, durationMs = 60_000)
        fun confirms(video: YouTubeVideo, sample: PlaybackSample): Boolean {
            val pending = PlaybackMatcher(video, 1_000)
            pending.sample(sample, 2_000, 20)
            return pending.sample(sample.copy(positionMs = 4_000), 4_000, 40) != null
        }
        assertTrue(confirms(card, playing.copy(durationMs = 59_000)))
        assertFalse(confirms(card, playing.copy(durationMs = 58_999)))
        assertFalse(confirms(card, playing.copy(title = "My video 2")))
        assertFalse(confirms(card.copy(durationMs = null), playing))
        assertFalse(confirms(card.copy(durationMs = 20_000), playing.copy(durationMs = 20_000)))
        assertFalse(confirms(card.copy(channelTitle = "Another channel"), playing))
    }

    @Test
    fun autoplayCannotReassignProgressToTheOriginalVideo() {
        for (next in listOf(
            playing.copy(title = "New title"),
            playing.copy(artist = "New channel"),
            playing.copy(durationMs = 90_000),
            playing.copy(videoId = "v0000000002"),
        )) {
            val playingVideo = PlaybackMatcher(video, 1_000)
            playingVideo.sample(playing, 2_000, 20)
            playingVideo.sample(playing.copy(positionMs = 4_000), 4_000, 40)
            assertNull(playingVideo.sample(next, 14_000, 140))
            assertTrue(playingVideo.finished)
            assertNull(playingVideo.sample(playing, 24_000, 240))
        }
    }
}
