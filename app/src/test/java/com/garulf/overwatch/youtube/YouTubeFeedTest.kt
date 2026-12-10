package com.garulf.overwatch.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeFeedTest {
    private val ch1 = ChannelId("UC0000000000000000000001")

    private fun feed(name: String, channel: ChannelId = ch1) =
        parseFeed(javaClass.getResource("/youtube/$name")!!.readText(), channel)

    @Test
    fun parsesEntries() {
        val videos = feed("uploads-ch1.xml").videos
        assertEquals(
            listOf(
                FeedVideo("v0000000001", "First Video", 1796828400000L),
                FeedVideo("v0000000002", "Tips & Tricks", 1796725800000L),
                FeedVideo("v0000000003", "Old Video", 1796112000000L),
            ),
            videos,
        )
    }

    @Test
    fun channelTitleFromAuthor() {
        assertEquals("Test Channel One", feed("uploads-ch1.xml").title)
        assertEquals(ch1, feed("uploads-ch1.xml").channelId)
    }

    @Test
    fun offsetTimesConverted() {
        val video = feed("channel-ch2.xml", ChannelId("UC0000000000000000000002")).videos.first { it.videoId == "v0000000004" }
        assertEquals(1796864400000L, video.publishedAt)
    }

    @Test
    fun shortsDropped() {
        val ids = feed("channel-ch2.xml", ChannelId("UC0000000000000000000002")).videos.map { it.videoId }
        assertEquals(listOf("v0000000004", "v0000000005"), ids)
    }

    @Test
    fun entriesMissingFieldsSkipped() {
        assertEquals(listOf("v0000000006"), feed("missing-fields.xml").videos.map { it.videoId })
    }

    @Test
    fun emptyFeedHasNoVideos() {
        val empty = feed("empty.xml")
        assertTrue(empty.videos.isEmpty())
        assertEquals("Test Channel One", empty.title)
    }

    @Test
    fun feedWithoutAuthorHasNoTitle() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><title>Videos</title></feed>"""
        assertNull(parseFeed(xml, ch1).title)
    }

    @Test
    fun doctypeRejected() {
        assertThrows(YouTubeFeedException.Unreadable::class.java) { feed("doctype.xml") }
    }

    @Test
    fun nonFeedRootRejected() {
        val xml = "<html><body>Before you continue</body></html>"
        assertThrows(YouTubeFeedException.Unreadable::class.java) { parseFeed(xml, ch1) }
    }
}
