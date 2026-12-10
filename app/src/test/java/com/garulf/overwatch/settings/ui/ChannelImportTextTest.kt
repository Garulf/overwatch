package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelParse
import com.garulf.overwatch.youtube.ChannelSeed
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelImportTextTest {
    private fun seeds(n: Int) = List(n) { ChannelSeed(ChannelId("UC%022d".format(it + 1)), null) }

    @Test
    fun promptCounts() {
        assertEquals(listOf("Add 3 YouTube channels to this TV?"), channelImportLines(ChannelParse(seeds(3), 0, 0)))
        assertEquals(listOf("Add 1 YouTube channel to this TV?"), channelImportLines(ChannelParse(seeds(1), 0, 0)))
    }

    @Test
    fun skippedLines() {
        assertEquals(
            listOf(
                "Add 2 YouTube channels to this TV?",
                "2 handles skipped. Handles can't be looked up; use channel IDs.",
                "1 line not understood.",
            ),
            channelImportLines(ChannelParse(seeds(2), 2, 1)),
        )
        assertEquals(
            listOf(
                "Add 1 YouTube channel to this TV?",
                "1 handle skipped. Handles can't be looked up; use channel IDs.",
                "2 lines not understood.",
            ),
            channelImportLines(ChannelParse(seeds(1), 1, 2)),
        )
    }

    @Test
    fun nothingFound() {
        assertEquals(listOf("No channel IDs found."), channelImportLines(ChannelParse(emptyList(), 0, 0)))
        assertEquals(
            listOf("No channel IDs found.", "1 handle skipped. Handles can't be looked up; use channel IDs."),
            channelImportLines(ChannelParse(emptyList(), 1, 0)),
        )
    }

    @Test
    fun addMessages() {
        assertEquals(
            "Added 2 channels. 1 already added. 3 left out (200-channel limit).",
            channelAddMessage(AddResult(2, 1, 3)),
        )
        assertEquals("Added 1 channel.", channelAddMessage(AddResult(1, 0, 0)))
        assertEquals("Added 0 channels. 2 already added.", channelAddMessage(AddResult(0, 2, 0)))
    }
}
