package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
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

    private val clientId = "123456789012-abcdefghijklmnopqrstuvwxyz012345.apps.googleusercontent.com"

    @Test
    fun clientIdCheck() {
        assertNull(checkClientId(clientId))
        assertNull(checkClientId("  $clientId  "))
        assertEquals(INVALID_CLIENT_ID, checkClientId("hello"))
        assertEquals(INVALID_CLIENT_ID, checkClientId("123.apps.googleusercontent.com.evil"))
    }

    @Test
    fun clientSecretCheck() {
        assertNull(checkClientSecret("test-client-secret-0001"))
        assertEquals(INVALID_CLIENT_SECRET, checkClientSecret(""))
        assertEquals(INVALID_CLIENT_SECRET, checkClientSecret("has a space"))
    }

    @Test
    fun accountSubtitles() {
        val zone = ZoneOffset.UTC
        assertEquals("Not signed in", youtubeAccountSubtitle(null, 0, now, zone))
        val account = YouTubeAccount("t", "Test Channel", lastSuccess)
        assertEquals("Signed in as Test Channel · not synced yet", youtubeAccountSubtitle(account, 0, now, zone))
        assertEquals(
            "Signed in as Test Channel · 42 channels synced Yesterday",
            youtubeAccountSubtitle(account.copy(lastSyncAt = lastSuccess), 42, now, zone),
        )
        assertEquals("Signed in · not synced yet", youtubeAccountSubtitle(account.copy(accountTitle = null), 0, now, zone))
        assertEquals("Signed out by Google. Sign in again.", youtubeAccountSubtitle(account.copy(refreshToken = null), 3, now, zone))
    }

    @Test
    fun syncMessages() {
        assertEquals("Synced 1 channel", syncResultMessage(SyncResult.Synced(1)))
        assertEquals("Synced 12 channels", syncResultMessage(SyncResult.Synced(12)))
        assertEquals("Couldn't reach YouTube. The saved list stays.", syncResultMessage(SyncResult.Failed))
        assertEquals("Signed out by Google. Sign in again.", syncResultMessage(SyncResult.NeedsSignIn))
        assertEquals("Not signed in", syncResultMessage(SyncResult.NotSignedIn))
        assertEquals("Add the Google Cloud client first.", syncResultMessage(SyncResult.NoClient))
        assertEquals(
            "Google didn't accept the client. Check the client ID and secret, and that its type is TVs and Limited Input devices.",
            syncResultMessage(SyncResult.ClientRejected),
        )
    }

    @Test
    fun syncedChannelSubtitleSaysWhereItCameFrom() {
        val synced = info(lastSuccess, lastSuccess, false).copy(synced = true)
        assertEquals("From YouTube subscriptions · Updated Yesterday", channelSubtitle(synced, now, ZoneOffset.UTC))
    }

    @Test
    fun verificationUrlLosesOnlyItsScheme() {
        assertEquals("www.google.com/device", withoutScheme("https://www.google.com/device"))
        assertEquals("google.com/device", withoutScheme("google.com/device"))
    }
}
