package com.garulf.overwatch.household.ui

import com.garulf.overwatch.household.HouseholdActivity
import com.garulf.overwatch.household.HouseholdCard
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamPresence
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdFormatTest {
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val zone = ZoneOffset.UTC
    private val minute = 60_000L
    private val kid = Profile(ProfileId("p00000001"), "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, null)

    private fun session(
        season: Int? = 1,
        episode: Int? = 2,
        offset: Long? = 10 * minute,
        duration: Long? = 30 * minute,
        player: String? = "Test TV",
        paused: Boolean = false,
    ) = PlexSession(1002, "Test Show", season, episode, offset, duration, player, paused, "/library/metadata/7/art/1")

    private fun row(activity: HouseholdActivity?, you: Boolean = false, owner: Boolean = false, profile: Profile = kid) =
        householdRow(HouseholdCard(profile, you, activity), owner, now, zone)

    @Test
    fun watchingEpisode() {
        val row = row(HouseholdActivity.Watching(session()))
        assertEquals("WATCHING NOW \u00b7 TEST TV", row.status)
        assertTrue(row.live)
        assertEquals("Test Kid is watching Test Show", row.line)
        assertEquals("S1 \u00b7 E2 \u00b7 20 MIN LEFT", row.sub)
        assertEquals(0.333f, row.progress!!, 0.001f)
        assertEquals(PlexArt("/library/metadata/7/art/1", PlexArtSizes.WIDE), row.art)
    }

    @Test
    fun pausedMovieNoPlayer() {
        val row = row(HouseholdActivity.Watching(session(season = null, episode = null, player = null, paused = true)))
        assertEquals("PAUSED", row.status)
        assertFalse(row.live)
        assertEquals(HouseholdPresence.ONLINE, row.presence)
        assertEquals("20 MIN LEFT", row.sub)
    }

    @Test
    fun pausedWithPlayer() {
        assertEquals("PAUSED \u00b7 TEST TV", row(HouseholdActivity.Watching(session(paused = true))).status)
    }

    @Test
    fun minutesRoundUp() {
        val row = row(HouseholdActivity.Watching(session(offset = 10 * minute - 1)))
        assertEquals("S1 \u00b7 E2 \u00b7 21 MIN LEFT", row.sub)
    }

    @Test
    fun unknownRemainingIsLeftOut() {
        val row = row(HouseholdActivity.Watching(session(offset = null)))
        assertEquals("S1 \u00b7 E2", row.sub)
        assertNull(row.progress)
        assertNull(row(HouseholdActivity.Watching(session(season = null, episode = null, duration = null))).sub)
    }

    @Test
    fun playingSteam() {
        val row = row(HouseholdActivity.Playing(SteamPresence("76561198000000001", "Team Fortress 2", 440)))
        assertEquals("PLAYING NOW \u00b7 STEAM", row.status)
        assertTrue(row.live)
        assertEquals(HouseholdPresence.LIVE, row.presence)
        assertEquals("Test Kid is playing Team Fortress 2", row.line)
        assertEquals(SteamArt(440, SteamArtKind.HEADER), row.art)
        assertNull(row.sub)
        assertNull(row.progress)
    }

    @Test
    fun lastHere() {
        val at = now.minusSeconds(2 * 3600).toEpochMilli()
        val row = row(HouseholdActivity.LastHere(LastLaunch("Test Game", at)))
        assertEquals("LAST ON THIS TV \u00b7 2 HRS AGO", row.status)
        assertFalse(row.live)
        assertEquals(HouseholdPresence.OFFLINE, row.presence)
        assertEquals("Test Kid opened Test Game", row.line)
        assertNull(row.art)
    }

    @Test
    fun lastHereUnknownTitle() {
        val row = row(HouseholdActivity.LastHere(LastLaunch(null, now.minusSeconds(120).toEpochMilli())))
        assertEquals("Test Kid used this TV", row.line)
        assertEquals("LAST ON THIS TV \u00b7 2 MIN AGO", row.status)
    }

    @Test
    fun nothingYet() {
        val row = row(null)
        assertEquals("NOTHING YET", row.status)
        assertFalse(row.live)
        assertNull(row.art)
        assertNull(row.progress)
        assertNotNull(row.line)
    }

    @Test
    fun tags() {
        val owner = Profile(OWNER_PROFILE, "Owner", AvatarArt.ORBIT, AccentColor.BLUE, null, null)
        assertEquals("YOU", row(null, you = true, owner = true, profile = owner).tag)
        assertEquals("YOU", row(null, you = true).tag)
        assertEquals("OWNER", row(null, owner = true, profile = owner).tag)
        assertNull(row(null).tag)
        assertTrue(row(null, you = true).you)
        assertFalse(row(null, owner = true, profile = owner).you)
        assertEquals("household:p00000001", row(null).key)
    }
}
