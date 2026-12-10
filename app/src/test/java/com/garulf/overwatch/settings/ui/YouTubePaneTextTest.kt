package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.YouTubeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class YouTubePaneTextTest {
    private val id = "UC0000000000000000000001"
    private val handleCopy = "Handles like @name can't be looked up on the TV. Use the channel ID instead."
    private val invalidCopy = "That isn't a channel ID or a youtube.com/channel/ link."
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val lastSuccess = 1796828400000L

    private fun info(attempt: Long?, success: Long?, failing: Boolean) =
        ChannelInfo(ChannelId(id), "Test Channel One", attempt, success, failing)

    @Test
    fun subtitles() {
        assertEquals("Not set up", youtubeSubtitle(YouTubeStatus.NotSetUp, 0))
        assertEquals("Checking YouTube...", youtubeSubtitle(YouTubeStatus.Loading, 3))
        assertEquals("3 channels", youtubeSubtitle(YouTubeStatus.Ready(0), 3))
        assertEquals("1 channel", youtubeSubtitle(YouTubeStatus.Ready(0), 1))
        assertEquals("5 channels · 2 couldn't be updated", youtubeSubtitle(YouTubeStatus.Ready(2), 5))
        assertEquals("YouTube unreachable", youtubeSubtitle(YouTubeStatus.Unreachable, 3))
    }

    @Test
    fun channelSubtitles() {
        assertEquals("Not loaded yet", channelSubtitle(info(null, null, false), now, ZoneOffset.UTC))
        assertEquals("Couldn't load this channel", channelSubtitle(info(lastSuccess, null, true), now, ZoneOffset.UTC))
        assertEquals(
            "Couldn't update. Showing what was saved.",
            channelSubtitle(info(lastSuccess, lastSuccess, true), now, ZoneOffset.UTC),
        )
        assertEquals("Updated Yesterday", channelSubtitle(info(lastSuccess, lastSuccess, false), now, ZoneOffset.UTC))
    }

    @Test
    fun checkEntryCases() {
        assertEquals(ChannelEntryCheck.Valid(ChannelId(id)), checkChannelEntry(id))
        assertEquals(
            ChannelEntryCheck.Valid(ChannelId(id)),
            checkChannelEntry("https://www.youtube.com/channel/$id"),
        )
        assertEquals(ChannelEntryCheck.Invalid(handleCopy), checkChannelEntry("@testname"))
        assertEquals(ChannelEntryCheck.Invalid(handleCopy), checkChannelEntry("https://www.youtube.com/@testname"))
        assertEquals(ChannelEntryCheck.Invalid(invalidCopy), checkChannelEntry("hello"))
        assertEquals(ChannelEntryCheck.Invalid(invalidCopy), checkChannelEntry("UC000000000000000000001"))
    }

    @Test
    fun addResultMessages() {
        assertNull(addResultMessage(AddResult(added = 1, alreadyThere = 0, overLimit = 0)))
        assertEquals("That channel is already added.", addResultMessage(AddResult(0, 1, 0)))
        assertEquals("This TV has 200 channels already. Remove one first.", addResultMessage(AddResult(0, 0, 1)))
    }

    private fun actionsAdding(add: suspend (String) -> String?) = YouTubeActions.Unavailable.copy(addChannel = add)

    @Test
    fun unexpectedAddFailureSaysSo() = kotlinx.coroutines.test.runTest {
        val message = addChannelOrLog(actionsAdding { error("disk full") }, id)
        assertEquals("Couldn't add that channel.", message)
    }

    @Test
    fun invalidEntryKeepsItsOwnCopy() = kotlinx.coroutines.test.runTest {
        val message = addChannelOrLog(actionsAdding { (checkChannelEntry(it) as? ChannelEntryCheck.Invalid)?.message }, "hello")
        assertEquals(invalidCopy, message)
    }
}
