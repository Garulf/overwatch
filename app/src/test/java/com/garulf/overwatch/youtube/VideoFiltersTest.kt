package com.garulf.overwatch.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFiltersTest {
    private val now = 1796864400000L
    private val day = 24 * 3_600_000L

    private fun video(id: String, at: Long) = YouTubeVideo(id, ChannelId("UC0000000000000000000001"), "Test Channel One", "Title $id", at)

    private val today = video("v0000000001", now - 1_000)
    private val edge = video("v0000000002", now - 7 * day)
    private val old = video("v0000000003", now - 7 * day - 1)
    private val all = listOf(today, edge, old)

    @Test
    fun weekKeepsLastSevenDays() {
        assertEquals(listOf(today, edge), filterVideos(all, VideoFilter.WEEK, now))
        assertEquals(all, filterVideos(all, VideoFilter.ALL, now))
    }

    @Test
    fun countsMatchFilters() {
        assertEquals(mapOf(VideoFilter.ALL to 3, VideoFilter.WEEK to 2), videoFilterCounts(all, now))
    }
}
