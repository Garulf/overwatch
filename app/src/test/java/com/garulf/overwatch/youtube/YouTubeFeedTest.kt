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

    private fun atom(vararg entries: String) =
        """<feed xmlns="http://www.w3.org/2005/Atom" xmlns:yt="http://www.youtube.com/xml/schemas/2015">""" +
            entries.joinToString("") + "</feed>"

    private fun entry(id: String, published: String, title: String = "T") =
        "<entry><yt:videoId>$id</yt:videoId><title>$title</title><published>$published</published></entry>"

    @Test
    fun videosSortedNewestFirstWhateverTheFeedOrder() {
        val xml = atom(
            entry("v0000000001", "2026-12-01T10:00:00+00:00"),
            entry("v0000000002", "2026-12-03T10:00:00+00:00"),
            entry("v0000000003", "2026-12-02T10:00:00+00:00"),
        )
        assertEquals(listOf("v0000000002", "v0000000003", "v0000000001"), parseFeed(xml, ch1).videos.map { it.videoId })
    }

    @Test
    fun blankTitleBecomesTheVideoId() {
        val xml = atom(entry("v0000000001", "2026-12-01T10:00:00+00:00", title = "   "))
        assertEquals("v0000000001", parseFeed(xml, ch1).videos.single().title)
    }

    @Test
    fun videoIdOfTheWrongLengthSkipped() {
        val xml = atom(
            entry("v000000001", "2026-12-01T10:00:00+00:00"),
            entry("v00000000012", "2026-12-01T10:00:00+00:00"),
            entry("v0000000003", "2026-12-01T10:00:00+00:00"),
        )
        assertEquals(listOf("v0000000003"), parseFeed(xml, ch1).videos.map { it.videoId })
    }

    @Test
    fun unparseablePublishedSkipped() {
        val xml = atom(
            entry("v0000000001", "yesterday"),
            entry("v0000000002", "2026-12-01T10:00:00+00:00"),
        )
        assertEquals(listOf("v0000000002"), parseFeed(xml, ch1).videos.map { it.videoId })
    }
}
