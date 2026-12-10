package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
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

    private fun TestScope.repository(
        sources: Sources = Sources(),
        counts: Counts = Counts(),
        plexSessions: suspend () -> List<PlexSession>? = { counts.sessions++; sources.sessions },
        adminUserId: suspend () -> Long? = { counts.admin++; 1001L },
        presence: suspend (List<String>) -> Map<String, SteamPresence>? = { counts.presence++; sources.presence },
    ) = HouseholdRepository(
        profiles = MutableStateFlow(listOf(owner, kid)),
        active = MutableStateFlow(OWNER_PROFILE),
        steamIds = MutableStateFlow(mapOf(kidId.value to steamId)),
        plexSessions = plexSessions,
        plexConfigured = MutableStateFlow(sources.plexConfigured),
        adminUserId = adminUserId,
        presence = presence,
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
        val playing = HouseholdActivity.Playing(game)
        val state = withTimeout(5_000) { repository(sources).state().first { it.cards[1].activity == playing } }
        assertEquals(listOf("Owner", "Test Kid"), state.cards.map { it.profile.name })
        assertFalse(state.partial)
    }

    @Test
    fun partialWhenSourceFails() = runTest {
        assertTrue(withTimeout(5_000) { repository(Sources(sessions = null)).state().first { it.partial } }.partial)
        assertTrue(withTimeout(5_000) { repository(Sources(presence = null)).state().first { it.partial } }.partial)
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
        val second = launch { repository.state().collect {} }
        runCurrent()
        second.cancel()
        assertEquals(2, counts.admin)
    }

    private val episode = PlexSession(1002, "Test Show", 1, 2, 600_000, 1_800_000, "Test TV", false, null)

    @Test
    fun firstStateDoesNotWaitForSlowSources() = runTest {
        val repository = repository(
            plexSessions = { awaitCancellation() },
            adminUserId = { awaitCancellation() },
            presence = { awaitCancellation() },
            sources = Sources(launch = LastLaunch("Test Show", 5_000)),
        )
        val state = withTimeout(5_000) { repository.state().first() }
        assertEquals(listOf("Owner", "Test Kid"), state.cards.map { it.profile.name })
        assertEquals(HouseholdActivity.LastHere(LastLaunch("Test Show", 5_000)), state.cards[0].activity)
        assertFalse(state.partial)
    }

    @Test
    fun sourcesRunConcurrently() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()
        val repository = repository(
            plexSessions = { started += "sessions"; gate.await(); emptyList() },
            adminUserId = { started += "admin"; gate.await(); 1001L },
            presence = { started += "presence"; gate.await(); emptyMap() },
        )
        val job = launch { repository.state().collect {} }
        runCurrent()
        assertEquals(setOf("sessions", "admin", "presence"), started.toSet())
        job.cancel()
    }

    @Test
    fun mergesEachSourceAsItArrives() = runTest {
        val sessionsGate = CompletableDeferred<List<PlexSession>>()
        val states = mutableListOf<HouseholdState>()
        val repository = repository(
            plexSessions = { sessionsGate.await() },
            presence = { mapOf(steamId to game) },
        )
        val job = launch { repository.state().collect { states += it } }
        runCurrent()
        assertEquals(HouseholdActivity.Playing(game), states.last().cards[1].activity)
        val before = states.size
        sessionsGate.complete(listOf(episode))
        runCurrent()
        assertTrue(states.size > before)
        assertFalse(states.last().partial)
        job.cancel()
    }

    @Test
    fun slowSourceTimesOutAsPartial() = runTest {
        val states = mutableListOf<HouseholdState>()
        val repository = repository(plexSessions = { awaitCancellation() })
        val job = launch { repository.state().collect { states += it } }
        runCurrent()
        assertFalse(states.last().partial)
        advanceTimeBy(HOUSEHOLD_SOURCE_TIMEOUT_MS + 1)
        runCurrent()
        assertTrue(states.last().partial)
        job.cancel()
    }

    @Test
    fun laterPollsKeepTheLastAnswersWhileRefreshing() = runTest {
        val states = mutableListOf<HouseholdState>()
        var calls = 0
        val repository = repository(
            presence = { if (++calls == 1) mapOf(steamId to game) else awaitCancellation() },
        )
        val job = launch { repository.state().collect { states += it } }
        runCurrent()
        val settled = states.size
        advanceTimeBy(30_001)
        runCurrent()
        assertTrue(states.size > settled)
        states.drop(settled).forEach { assertEquals(HouseholdActivity.Playing(game), it.cards[1].activity) }
        job.cancel()
    }

    @Test
    fun failedAdminLookupIsAskedAgainNextPoll() = runTest {
        var asks = 0
        val repository = repository(adminUserId = { asks++; if (asks == 1) null else 1001L })
        val job = launch { repository.state().collect {} }
        runCurrent()
        advanceTimeBy(30_001)
        runCurrent()
        advanceTimeBy(30_001)
        runCurrent()
        assertEquals(2, asks)
        job.cancel()
    }
}
