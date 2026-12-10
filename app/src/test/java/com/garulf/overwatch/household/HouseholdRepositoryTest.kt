package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdRepositoryTest {
    private val kidId = ProfileId("p00000001")
    private val owner = Profile(OWNER_PROFILE, "Owner", AvatarArt.ORBIT, AccentColor.BLUE, null, null)
    private val kid = Profile(kidId, "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, null)
    private val steamId = "76561198000000001"
    private val game = SteamPresence(steamId, "Team Fortress 2", 440)

    private class Counts {
        var sessions = 0
        var presence = 0
        var admin = 0
        var launches = 0
    }

    private class Sources(
        var sessions: List<PlexSession>? = emptyList(),
        var presence: Map<String, SteamPresence>? = emptyMap(),
        var launch: LastLaunch? = null,
        var plexConfigured: Boolean = true,
        var steamConfigured: Boolean = true,
    )

    private fun TestScope.repository(sources: Sources = Sources(), counts: Counts = Counts()) = HouseholdRepository(
        profiles = MutableStateFlow(listOf(owner, kid)),
        active = MutableStateFlow(OWNER_PROFILE),
        steamIds = MutableStateFlow(mapOf(kidId.value to steamId)),
        plexSessions = { counts.sessions++; sources.sessions },
        plexConfigured = MutableStateFlow(sources.plexConfigured),
        adminUserId = { counts.admin++; 1001L },
        presence = { counts.presence++; sources.presence },
        steamConfigured = MutableStateFlow(sources.steamConfigured),
        lastLaunch = { counts.launches++; sources.launch },
        io = StandardTestDispatcher(testScheduler),
        pollMs = 30_000,
    )

    @Test
    fun pollsWhileCollected() = runTest {
        val counts = Counts()
        val job = launch { repository(counts = counts).state().collect {} }
        runCurrent()
        assertEquals(1, counts.sessions)
        advanceTimeBy(30_001)
        runCurrent()
        assertEquals(2, counts.sessions)
        job.cancel()
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals(2, counts.sessions)
    }

    @Test
    fun loadsAtOnce() = runTest {
        val sources = Sources(presence = mapOf(steamId to game))
        val state = withTimeout(5_000) { repository(sources).state().first() }
        assertEquals(listOf("Owner", "Test Kid"), state.cards.map { it.profile.name })
        assertEquals(HouseholdActivity.Playing(game), state.cards[1].activity)
        assertFalse(state.partial)
    }

    @Test
    fun partialWhenSourceFails() = runTest {
        assertTrue(withTimeout(5_000) { repository(Sources(sessions = null)).state().first() }.partial)
        assertTrue(withTimeout(5_000) { repository(Sources(presence = null)).state().first() }.partial)
    }

    @Test
    fun unconfiguredSourceIsNotAskedAndNotPartial() = runTest {
        val counts = Counts()
        val sources = Sources(sessions = null, presence = null, plexConfigured = false, steamConfigured = false)
        val state = withTimeout(5_000) { repository(sources, counts).state().first() }
        assertFalse(state.partial)
        assertEquals(0, counts.sessions)
        assertEquals(0, counts.presence)
    }

    @Test
    fun lastLaunchFillsInWhenNothingElse() = runTest {
        val launch = LastLaunch("Test Show", 5_000)
        val state = withTimeout(5_000) { repository(Sources(launch = launch)).state().first() }
        assertEquals(HouseholdActivity.LastHere(launch), state.cards[0].activity)
    }

    @Test
    fun adminIdAskedOncePerCollection() = runTest {
        val counts = Counts()
        val repository = repository(counts = counts)
        val job = launch { repository.state().collect {} }
        runCurrent()
        advanceTimeBy(65_000)
        runCurrent()
        job.cancel()
        assertTrue(counts.sessions >= 3)
        assertEquals(1, counts.admin)
        withTimeout(5_000) { repository.state().first() }
        assertEquals(2, counts.admin)
    }
}
