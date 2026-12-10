package com.garulf.overwatch.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelIdsTest {
    private val one = "UC0000000000000000000001"
    private val two = "UC0000000000000000000002"
    private val three = "UC0000000000000000000003"

    @Test
    fun bareIdAccepted() {
        assertEquals(ChannelId(one), parseChannelId(one))
    }

    @Test
    fun idTrimmed() {
        assertEquals(ChannelId(one), parseChannelId("  $one \n"))
    }

    @Test
    fun channelUrlForms() {
        listOf(
            "https://www.youtube.com/channel/$one",
            "youtube.com/channel/$one/videos",
            "https://m.youtube.com/channel/$one?si=abc",
        ).forEach { assertEquals(it, ChannelId(one), parseChannelId(it)) }
    }

    @Test
    fun wrongLengthRejected() {
        assertNull(parseChannelId(one.dropLast(1)))
        assertNull(parseChannelId(one + "0"))
        assertNull(parseChannelId(one + "000"))
    }

    @Test
    fun otherHostRejected() {
        assertNull(parseChannelId("https://example.com/channel/$one"))
    }

    @Test
    fun handleIsNotAnId() {
        listOf("@testchannel", "https://www.youtube.com/@testchannel").forEach {
            assertNull(it, parseChannelId(it))
            assertTrue(it, looksLikeHandle(it))
        }
        assertFalse(looksLikeHandle(one))
    }

    @Test
    fun uploadsPlaylistId() {
        assertEquals("UULF0000000000000000000001", ChannelId(one).uploadsPlaylistId())
    }

    @Test
    fun listParsesLinesAndDedups() {
        val text = listOf(
            one,
            "https://www.youtube.com/channel/$two/videos",
            "  $one  ",
            "@testchannel",
            "https://www.youtube.com/@another",
            "hello",
        ).joinToString("\n")
        val parsed = parseChannelList(text)
        assertEquals(listOf(ChannelSeed(ChannelId(one), null), ChannelSeed(ChannelId(two), null)), parsed.seeds)
        assertEquals(2, parsed.handles)
        assertEquals(1, parsed.unreadable)
    }

    @Test
    fun takeoutCsvGivesTitles() {
        val text = "\uFEFF" + listOf(
            "Channel Id,Channel Url,Channel Title",
            "$one,http://www.youtube.com/channel/$one,Test Channel One",
            "$two,http://www.youtube.com/channel/$two,Test Channel Two",
            "$three,http://www.youtube.com/channel/$three,\"Test, Channel Three\"",
            "$one,http://www.youtube.com/channel/$one,Test Channel One",
        ).joinToString("\r\n")
        val parsed = parseChannelList(text)
        assertEquals(
            listOf(
                ChannelSeed(ChannelId(one), "Test Channel One"),
                ChannelSeed(ChannelId(two), "Test Channel Two"),
                ChannelSeed(ChannelId(three), "Test, Channel Three"),
            ),
            parsed.seeds,
        )
        assertEquals(0, parsed.handles)
        assertEquals(0, parsed.unreadable)
    }

    @Test
    fun splitCsvHandlesQuotes() {
        assertEquals(listOf("a", "b, c", "d \"e\""), splitCsvLine("a,\"b, c\",\"d \"\"e\"\"\""))
    }

    @Test
    fun sanitizeDropsInvalidAndDuplicatesAndCaps() {
        assertEquals(listOf(one), sanitizeChannels(listOf(one, "nope", one)))
        val many = (1..MAX_CHANNELS + 1).map { "UC" + it.toString().padStart(22, '0') }
        assertEquals(MAX_CHANNELS, sanitizeChannels(many).size)
    }
}
