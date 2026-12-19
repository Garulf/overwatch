package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupChecksTest {
    @Test
    fun plexLinkAndExpiredSignInHaveDifferentDestinations() {
        val unlinked = plexCheck(PlexStatus.NotLinked, 123, null)
        assertEquals(Setting.PLEX_USER, unlinked.setting)
        assertNull(unlinked.lastSuccess)
        assertEquals(Setting.PLEX, plexCheck(PlexStatus.NeedsSignIn, null, null).setting)
        assertEquals(Readiness.OPTIONAL, plexCheck(PlexStatus.SignedOut, null, null).state)
    }

    @Test
    fun steamSeparatesTheSharedKeyFromTheActiveProfilesId() {
        fun check(key: Boolean, id: Boolean, status: SteamStatus = SteamStatus.NotSetUp) =
            steamCheck(status, key, id, null, null)
        assertEquals(Readiness.OPTIONAL, check(false, false).state)
        assertEquals(Setting.STEAM_ID, check(true, false).setting)
        assertEquals(Setting.STEAM_KEY, check(false, true).setting)
        assertEquals(Setting.STEAM_KEY, check(true, true, SteamStatus.KeyRejected).setting)
        assertEquals(Readiness.ACTION, check(true, true, SteamStatus.Private).state)
    }

    @Test
    fun failedChannelAttemptsDoNotAdvanceTheLastSuccess() {
        val channels = listOf(
            ChannelInfo(ChannelId("one"), null, lastAttemptAt = 30, lastSuccessAt = 10, failing = true),
            ChannelInfo(ChannelId("two"), null, lastAttemptAt = 20, lastSuccessAt = 20, failing = false),
        )
        val check = channelCheck(YouTubeStatus.Ready(1), channels, null)
        assertEquals(Readiness.ACTION, check.state)
        assertEquals(20L, check.lastSuccess)
        assertTrue(check.detail.contains("1 couldn't be updated"))
    }

    @Test
    fun subscriptionsOnlyRequireAnAccountWhenUsed() {
        assertEquals(Readiness.OPTIONAL, subscriptionsCheck(false, null, 0, false).state)
        assertEquals(Readiness.ACTION, subscriptionsCheck(false, null, 0, true).state)
        assertEquals(Setting.GOOGLE_CLIENT, subscriptionsCheck(false, null, 1, false).setting)
        val expired = subscriptionsCheck(true, YouTubeAccount(lastSyncAt = 100), 3, false)
        assertEquals(Setting.GOOGLE_ACCOUNT, expired.setting)
        assertEquals(Readiness.ACTION, expired.state)
        assertEquals(100L, expired.lastSuccess)
    }

    @Test
    fun hostPairingAndPlaybackAppAreIndependent() {
        assertEquals(Setting.PC, hostCheck(false, false, HostState.NotSetUp, null, null).setting)
        assertEquals(Setting.PAIR, hostCheck(true, false, HostState.Checking, null, null).setting)
        val offline = hostCheck(true, true, HostState.Asleep, 42, null)
        assertEquals(42L, offline.lastSuccess)
        assertEquals(Readiness.ACTION, offline.state)
        assertEquals(Readiness.READY, clientCheck(StreamClient.OVERWATCH, installed = false).state)
        assertEquals(Readiness.ACTION, clientCheck(StreamClient.MOONLIGHT_APP, installed = false).state)
    }

    @Test
    fun disabledFeaturesDoNotRequirePermissions() {
        fun check(granted: Boolean, needed: Boolean) = permissionCheck("Access", "Feature", Setting.USAGE, granted, needed)
        assertEquals(Readiness.OPTIONAL, check(false, false).state)
        assertEquals(Readiness.ACTION, check(false, true).state)
        assertEquals(Readiness.READY, check(true, true).state)
    }
}
