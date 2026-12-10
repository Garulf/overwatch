package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdTest {
    private val kidId = ProfileId("p00000001")
    private val personId = ProfileId("p00000002")
    private val owner = profile(OWNER_PROFILE, "Owner", null)
    private val kid = profile(kidId, "Test Kid", PlexUserLink(1002, "test-uuid-2", "Test Kid", false))
    private val person = profile(personId, "Test Person", null)
    private val everyone = listOf(owner, kid, person)

    private fun profile(id: ProfileId, name: String, link: PlexUserLink?) =
        Profile(id, name, AvatarArt.ORBIT, AccentColor.BLUE, pinHash = null, plexUser = link)

    private fun session(userId: Long?, paused: Boolean = false, title: String = "Test Movie") =
        PlexSession(userId, title, null, null, 1_000, 10_000, "Test TV", paused, null)

    private val kidGame = SteamPresence("76561198000000001", "Team Fortress 2", 440)
    private val steamIds = mapOf(kidId.value to kidGame.steamId)
    private val presence = mapOf(kidGame.steamId to kidGame)
    private val launch = LastLaunch("Test Show", 5_000)

    private fun build(
        profiles: List<Profile> = everyone,
        active: ProfileId = OWNER_PROFILE,
        sessions: List<PlexSession> = emptyList(),
        adminUserId: Long? = 1001,
        presence: Map<String, SteamPresence> = emptyMap(),
        steamIds: Map<String, String> = this.steamIds,
        launches: Map<String, LastLaunch> = emptyMap(),
    ) = buildHousehold(profiles, active, sessions, adminUserId, presence, steamIds, launches)

    private fun HouseholdState.of(id: ProfileId) = cards.first { it.profile.id == id }

    private fun List<HouseholdCard>.of(id: ProfileId) = first { it.profile.id == id }.activity

    @Test
    fun playingPlexBeatsSteam() {
        val playing = session(1002)
        val cards = build(sessions = listOf(playing), presence = presence, launches = mapOf(kidId.value to launch))
        assertEquals(HouseholdActivity.Watching(playing), cards.of(kidId))
    }

    @Test
    fun steamBeatsPausedPlex() {
        val cards = build(sessions = listOf(session(1002, paused = true)), presence = presence)
        assertEquals(HouseholdActivity.Playing(kidGame), cards.of(kidId))
    }

    @Test
    fun pausedPlexBeatsLastLaunch() {
        val paused = session(1002, paused = true)
        val cards = build(sessions = listOf(paused), launches = mapOf(kidId.value to launch))
        assertEquals(HouseholdActivity.Watching(paused), cards.of(kidId))
    }

    @Test
    fun lastLaunchWhenNothingElse() {
        val cards = build(launches = mapOf(kidId.value to launch))
        assertEquals(HouseholdActivity.LastHere(launch), cards.of(kidId))
        assertNull(cards.of(personId))
    }

    @Test
    fun steamPresenceWithoutGameIsNotPlaying() {
        val idle = SteamPresence(kidGame.steamId, null, null)
        assertNull(build(presence = mapOf(idle.steamId to idle)).of(kidId))
    }

    @Test
    fun matchesByLinkId() {
        val watching = session(1002)
        val cards = build(sessions = listOf(session(1001), watching))
        assertEquals(HouseholdActivity.Watching(watching), cards.of(kidId))
    }

    @Test
    fun ownerMatchedByAdminId() {
        val watching = session(1001)
        assertEquals(HouseholdActivity.Watching(watching), build(sessions = listOf(watching)).of(OWNER_PROFILE))
    }

    @Test
    fun ownerMatchedByLocalId() {
        val watching = session(1)
        assertEquals(HouseholdActivity.Watching(watching), build(sessions = listOf(watching), adminUserId = null).of(OWNER_PROFILE))
    }

    @Test
    fun unlinkedOtherNeverMatched() {
        val cards = build(sessions = listOf(session(1001), session(1), session(null)))
        assertNull(cards.of(personId))
    }

    @Test
    fun linkedOwnerMatchesOnlyItsLinkId() {
        val linkedOwner = profile(OWNER_PROFILE, "Owner", PlexUserLink(1001, "test-uuid-1", "Test Owner", true))
        val cards = build(profiles = listOf(linkedOwner, kid), sessions = listOf(session(1)), adminUserId = 1001)
        assertNull(cards.of(OWNER_PROFILE))
    }

    @Test
    fun youFlagOnActive() {
        val cards = build(active = kidId)
        assertEquals(listOf(false, true, false), cards.map { it.you })
    }

    @Test
    fun cardsKeepProfileOrder() {
        val reordered = listOf(owner, person, kid)
        assertEquals(reordered, build(profiles = reordered).map { it.profile })
    }

    @Test
    fun noActiveMatchMeansNoYou() {
        assertTrue(build(active = ProfileId("gone")).none { it.you })
        assertFalse(build().isEmpty())
    }
}
