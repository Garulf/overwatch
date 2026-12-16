package com.garulf.overwatch.youtube

import android.app.Application
import android.database.MatrixCursor
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class YouTubeShelvesTest {
    private val channels = mapOf(7L to YouTubeShelf.RECOMMENDED, 3L to YouTubeShelf.SUBSCRIPTIONS, 8L to YouTubeShelf.OTHER)
    private val previews = MatrixCursor(
        arrayOf("package_name", "channel_id", "intent_uri", "title", "author", "duration_millis", "weight"),
    )

    private fun preview(
        channel: Long,
        id: String,
        weight: Int? = null,
        duration: Long? = null,
        owner: String = YOUTUBE_TV_PACKAGE,
    ) {
        previews.addRow(arrayOf<Any?>(owner, channel, watchUrl(id), " Video $id ", " ", duration, weight))
    }

    @Test
    fun channelsUseTheYouTubeKeyBeforeTheNameAndIgnoreOtherPublishers() {
        val rows = MatrixCursor(arrayOf("_id", "package_name", "system_channel_key", "display_name"))
        rows.addRow(arrayOf<Any?>(3, YOUTUBE_TV_PACKAGE, "yt_457", "Abonnements"))
        rows.addRow(arrayOf<Any?>(8, YOUTUBE_TV_PACKAGE, "yt_249", "Subscriptions"))
        rows.addRow(arrayOf<Any?>(7, YOUTUBE_TV_PACKAGE, "yt_158", null))
        rows.addRow(arrayOf<Any?>(2, "other.app", "yt_158", "Recommended for you"))
        assertEquals(channels, rows.readYouTubeChannels())
    }

    @Test
    fun onlyExactTitlesIdentifyChannelsWithUnknownOrMissingKeys() {
        val rows = MatrixCursor(arrayOf("_id", "package_name", "system_channel_key", "display_name"))
        rows.addRow(arrayOf<Any?>(7, YOUTUBE_TV_PACKAGE, null, "Recommended for you"))
        rows.addRow(arrayOf<Any?>(8, YOUTUBE_TV_PACKAGE, "yt_4579", "Top Subscriptions"))
        rows.addRow(arrayOf<Any?>(3, YOUTUBE_TV_PACKAGE, "new-key", "Subscriptions"))
        assertEquals(channels, rows.readYouTubeChannels())
    }

    @Test
    fun ranksEachShelfAndKeepsOtherVideosOnlyForPlaybackMatching() {
        preview(7, "11111111111", weight = 1)
        preview(8, "22222222222", weight = 99)
        preview(3, "33333333333", weight = 2)
        preview(7, "44444444444", weight = 3)
        preview(3, "11111111111", weight = 2, duration = 25_000)
        preview(7, "11111111111", weight = 0)
        preview(99, "55555555555")
        preview(7, "66666666666", owner = "other.app")
        preview(3, "bad-id")
        val result = previews.readYouTubePreviews(channels)
        assertNull(result.note)
        assertEquals(listOf("44444444444", "11111111111"), result.videos.map { it.videoId })
        assertEquals(listOf("33333333333", "11111111111"), result.subscriptions.map { it.videoId })
        assertEquals(25_000L, result.videos.last().durationMs)
        assertEquals("Video 11111111111", result.videos.last().title)
        assertNull(result.videos.last().channelTitle)
        assertEquals(
            listOf("11111111111", "22222222222", "33333333333", "44444444444", "55555555555"),
            result.allVideos.map { it.videoId },
        )
    }

    @Test
    fun fallsBackToFlatListingsWhenNoChannelCanBeRecognized() {
        preview(8, "11111111111", weight = 1)
        preview(9, "22222222222", weight = 5, duration = -1)
        preview(8, "11111111111", duration = 9_000)
        val result = previews.readYouTubePreviews(mapOf(8L to YouTubeShelf.OTHER))
        assertEquals(listOf("11111111111", "22222222222"), result.videos.map { it.videoId })
        assertEquals(9_000L, result.videos.first().durationMs)
        assertNull(result.videos.last().durationMs)
        assertEquals(result.videos, result.allVideos)
        assertTrue(result.subscriptions.isEmpty())
    }

    @Test
    fun legacyProjectionWithoutChannelOrWeightRemainsUsableAndBounded() {
        val rows = MatrixCursor(arrayOf("package_name", "intent_uri", "title"))
        repeat(110) { index ->
            rows.addRow(arrayOf(YOUTUBE_TV_PACKAGE, watchUrl(index.toString().padStart(11, '0')), "Title"))
        }
        val result = rows.readYouTubePreviews(channels)
        assertEquals(100, result.videos.size)
        assertEquals(result.videos, result.allVideos)
        assertTrue(result.subscriptions.isEmpty())
    }

    @Test
    fun emptyUnplayableAndOnlySubscriptionsHaveDifferentExplanations() {
        fun read() = previews.apply { moveToPosition(-1) }.readYouTubePreviews(channels)
        val empty = read()
        preview(7, "bad-id")
        val unsupported = read()
        preview(3, "11111111111")
        val onlySubscriptions = read()
        assertTrue(onlySubscriptions.videos.isEmpty())
        assertEquals("11111111111", onlySubscriptions.subscriptions.single().videoId)
        assertEquals(3, listOfNotNull(empty.note, unsupported.note, onlySubscriptions.note).distinct().size)
    }
}
