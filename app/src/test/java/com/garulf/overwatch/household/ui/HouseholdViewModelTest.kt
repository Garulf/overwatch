package com.garulf.overwatch.household.ui

import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.household.HouseholdRepository
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal val householdOwner = Profile(OWNER_PROFILE, "Owner", AvatarArt.ORBIT, AccentColor.BLUE, null, null)
internal val householdKid = Profile(ProfileId("p00000001"), "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, null)
internal val householdNow: Instant = Instant.parse("2026-12-10T12:00:00Z")

internal class FakeHouseholdSources(
    val profiles: MutableStateFlow<List<Profile>> = MutableStateFlow(listOf(householdOwner, householdKid)),
    var sessions: List<PlexSession>? = emptyList(),
    var launches: Map<String, LastLaunch> = emptyMap(),
    val active: MutableStateFlow<ProfileId> = MutableStateFlow(OWNER_PROFILE),
    var presence: Map<String, SteamPresence> = emptyMap(),
    val steamIds: Map<String, String> = emptyMap(),
)

/** A real repository over fake sources; the long poll never fires within a test. */
internal fun householdRepository(sources: FakeHouseholdSources) = HouseholdRepository(
    profiles = sources.profiles,
    active = sources.active,
    steamIds = MutableStateFlow(sources.steamIds),
    plexSessions = { sources.sessions },
    plexConfigured = MutableStateFlow(true),
    adminUserId = { 1001L },
    presence = { sources.presence },
    steamConfigured = MutableStateFlow(true),
    lastLaunch = { sources.launches[it.value] },
    io = Dispatchers.Unconfined,
    pollMs = 3_600_000,
)

internal fun householdViewModel(sources: FakeHouseholdSources) = HouseholdViewModel(
    OWNER_PROFILE,
    householdRepository(sources),
    { householdNow },
    { ZoneOffset.UTC },
    Dispatchers.Unconfined,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdViewModelTest {
    private val created = mutableListOf<HouseholdViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(sources: FakeHouseholdSources): HouseholdViewModel {
        val viewModel = householdViewModel(sources)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        created += viewModel
        return viewModel
    }

    @Test
    fun mapsCards() = runTest {
        val launch = LastLaunch("Test Game", householdNow.minusSeconds(7200).toEpochMilli())
        val vm = viewModel(FakeHouseholdSources(launches = mapOf(householdKid.id.value to launch)))
        val rows = vm.state.value.rows!!
        assertEquals(listOf("household:owner", "household:p00000001"), rows.map { it.key })
        assertEquals(listOf("YOU", null), rows.map { it.tag })
        assertEquals("NOTHING YET", rows[0].status)
        assertEquals("LAST ON THIS TV \u00b7 2 HRS AGO", rows[1].status)
        assertEquals("Test Kid opened Test Game", rows[1].line)
    }

    @Test
    fun ownerTagOnTheOwnersCardWhenSomeoneElseIsActive() = runTest {
        val vm = viewModel(FakeHouseholdSources(active = MutableStateFlow(householdKid.id)))
        assertEquals(listOf("OWNER", "YOU"), vm.state.value.rows!!.map { it.tag })
    }

    @Test
    fun aloneWhenOneProfile() = runTest {
        val vm = viewModel(FakeHouseholdSources(profiles = MutableStateFlow(listOf(householdOwner))))
        assertTrue(vm.state.value.alone)
        assertFalse(vm.state.value.partial)
    }

    @Test
    fun notAloneWithTwo() = runTest {
        assertFalse(viewModel(FakeHouseholdSources()).state.value.alone)
    }

    @Test
    fun partialPassedThrough() = runTest {
        val vm = viewModel(FakeHouseholdSources(sessions = null))
        assertTrue(vm.state.value.partial)
        assertEquals(2, vm.state.value.rows!!.size)
    }
}
