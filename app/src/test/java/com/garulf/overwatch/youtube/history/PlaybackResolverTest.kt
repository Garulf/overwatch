package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackResolverTest {
    private val playing = PlaybackSample(" A  video ", "Creator", 2_000, 60_000, playing = true)
    private val upload = YouTubeVideo("abc-d_12345", ChannelId("UC0000000000000000000001"), "Creator", "A video", 123L)
    private val preview = upload.copy(channelId = ChannelId(""), channelTitle = null, publishedAt = 0L, durationMs = 60_000)

    @Test
    fun suppliedIdTakesPriorityOverSimilarTitlesAndNeedsNoCatalogue() {
        val sample = playing.copy(videoId = "12345678901")
        val expected = YouTubeVideo("12345678901", ChannelId(""), "Creator", "A video", 0L, 60_000)
        assertEquals(expected, resolvePlayback(sample, emptyList()))
        assertEquals(expected, resolvePlayback(sample, listOf(upload)))
        assertEquals(expected.copy(channelTitle = null), resolvePlayback(sample.copy(artist = " "), emptyList()))
    }

    @Test
    fun contradictoryIdsAdsAndInvalidPlaybackNeverResolve() {
        listOf(
            playing.copy(videoId = ""),
            playing.copy(videoId = "1234567890!"),
            playing.copy(videoId = "123456789012"),
            playing.copy(videoId = upload.videoId, ad = true),
            playing.copy(videoId = upload.videoId, title = "   "),
            playing.copy(title = null),
            playing.copy(positionMs = -1),
            playing.copy(positionMs = 60_001),
            playing.copy(positionMs = 0, durationMs = 0),
            playing.copy(durationMs = MAX_PLAYBACK_MS + 1),
        ).forEach { assertNull(resolvePlayback(it, listOf(upload))) }
        assertNull(resolvePlayback(playing, listOf(upload.copy(videoId = "invalid"))))
    }

    @Test
    fun titleRequiresAnAgreeingChannelOrFullDuration() {
        val sample = playing.copy(artist = " creator ")
        assertEquals(upload.videoId, resolvePlayback(sample, listOf(upload))?.videoId)
        assertEquals(preview.videoId, resolvePlayback(playing.copy(artist = null), listOf(preview.copy(durationMs = 59_000)))?.videoId)
        assertNull(resolvePlayback(playing, listOf(preview.copy(durationMs = null))))
        assertNull(resolvePlayback(playing, listOf(preview.copy(durationMs = 58_999))))
        assertNull(resolvePlayback(playing.copy(durationMs = 29_999), listOf(preview.copy(durationMs = 29_999))))
        assertNull(resolvePlayback(playing, listOf(upload.copy(title = "A video 2"))))
        assertNull(resolvePlayback(playing, listOf(upload.copy(durationMs = 90_000))))
        assertNull(resolvePlayback(playing, listOf(preview.copy(channelTitle = "Someone else"))))
    }

    @Test
    fun ambiguitiesAreRejectedEvenWhenOneMatchHasMoreMetadata() {
        val other = preview.copy(videoId = "12345678901")
        assertNull(resolvePlayback(playing, listOf(upload, other)))
        assertNull(resolvePlayback(playing, listOf(other, upload)))
        assertNull(resolvePlayback(playing, listOf(upload, preview.copy(durationMs = 90_000))))
        assertNull(resolvePlayback(playing, listOf(preview, upload.copy(channelTitle = "Other creator"))))
        assertEquals(upload.videoId, resolvePlayback(playing, listOf(upload, other.copy(durationMs = 90_000)))?.videoId)
    }

    @Test
    fun duplicatesContributeMetadataAndStillRequirePlaybackToAdvance() {
        val expected = upload.copy(durationMs = 60_000)
        val resolved = checkNotNull(resolvePlayback(playing, listOf(preview, upload, preview)))
        assertEquals(expected, resolved)
        assertEquals(expected, resolvePlayback(playing, listOf(upload, preview)))
        val matcher = PlaybackMatcher(resolved, 1_000)
        assertNull(matcher.sample(playing, 2_000, 20))
        assertNull(matcher.sample(playing, 4_000, 40))
        assertEquals(expected, matcher.sample(playing.copy(positionMs = 6_000), 6_000, 60)?.video)
    }
}
