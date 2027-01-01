package com.garulf.overwatch.plex.live

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LiveViewModelTest {
    private val a = liveChannel("a")
    private val b = liveChannel("b")
    private val source = FakeLiveSource(
        lineup = listOf(a, b),
        schedule = mapOf(
            a.id to listOf(
                programme("One", LIVE_NOON, LIVE_NOON + LIVE_HOUR),
                programme("Two", LIVE_NOON + LIVE_HOUR, LIVE_NOON + 2 * LIVE_HOUR),
            ),
        ),
    )
    private val allowed = MutableStateFlow(true)
    private val store = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("live_test", Context.MODE_PRIVATE)
    private val me = ProfileId("owner")
    private val model by lazy { LiveViewModel(LiveGuide(listOf(source)) { LIVE_NOON }, LiveFavorites(store, me), allowed) { LIVE_NOON } }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun nothingIsAskedForWithoutPermission() {
        allowed.value = false
        model.onOpen()
        assertTrue(source.calls.isEmpty())
        allowed.value = true
        assertEquals(listOf(a, b), model.state.value.channels)
        allowed.value = false
        assertNull(model.state.value.channels)
        assertTrue(model.state.value.schedule.isEmpty())
    }

    @Test
    fun theNextProgrammeTakesOverWithoutAReload() = runTest {
        model.fill(a)
        val state = model.state.value
        assertEquals("One", state.nowOn(a, LIVE_NOON)?.title)
        assertEquals("Two", state.nextOn(a, LIVE_NOON)?.title)
        assertEquals("Two", state.nowOn(a, LIVE_NOON + LIVE_HOUR)?.title)
        assertNull(state.nextOn(a, LIVE_NOON + LIVE_HOUR))
        assertNull(state.nowOn(b, LIVE_NOON))
    }

    @Test
    fun onlyChannelsOnTheScreenLoadTheirSchedule() = runTest {
        assertTrue(model.state.value.schedule.isEmpty())
        assertTrue(source.calls.none { it.startsWith("programmes") })
        val passing = launch { model.fill(a) }
        runCurrent()
        passing.cancel()
        model.fill(b)
        assertEquals(mapOf(b.id to emptyList<Programme>()), model.state.value.schedule)
        assertEquals(1, source.calls.count { it.startsWith("programmes") })
    }

    @Test
    fun aScheduleIsTriedAgainBeforeGivingUp() = runTest {
        model.onOpen()
        source.problem = "Offline"
        model.fill(a)
        assertEquals(2, source.calls.count { it.startsWith("programmes") })
        assertEquals(emptyList<Programme>(), model.state.value.schedule[a.id])
        assertNull(model.state.value.failure)
        source.problem = null
        model.fill(a)
        assertEquals(2, model.state.value.schedule[a.id]?.size)
    }

    @Test
    fun aTunerLoadsItsWholeGuideAtOnce() = runTest {
        val seven = liveChannel("7.1", LiveOrigin.TUNER)
        val nine = liveChannel("9.1", LiveOrigin.TUNER)
        val tuner = FakeLiveSource(LiveOrigin.TUNER, listOf(seven, nine))
        val own = LiveViewModel(LiveGuide(listOf(tuner)) { LIVE_NOON }, LiveFavorites(store, me), allowed) { LIVE_NOON }
        assertEquals(setOf(seven.id, nine.id), own.state.value.schedule.keys)
        assertEquals(listOf("programmes 2"), tuner.calls.filter { it.startsWith("programmes") })
        own.viewModelScope.cancel()
    }

    @Test
    fun favoritesBelongToOnePersonAndUpdateTheirView() {
        model.show(LiveView.Favorites)
        assertEquals(emptyList<LiveChannel>(), model.state.value.channels)
        model.toggleFavorite(b)
        assertEquals(listOf(b), model.state.value.channels)
        assertEquals(setOf(b.id), LiveFavorites(store, me).ids.value)
        assertTrue(LiveFavorites(store, ProfileId("p00000002")).ids.value.isEmpty())
        model.toggleFavorite(b)
        assertEquals(emptyList<LiveChannel>(), model.state.value.channels)
    }

    @Test
    fun aCategoryShowsItsOwnChannels() {
        val news = model.state.value.categories.single()
        model.show(LiveView.InCategory(news))
        assertEquals(listOf(a), model.state.value.channels)
    }

    @Test
    fun aFailureIsShown() {
        source.problem = "Offline"
        assertEquals("Offline", model.state.value.failure)
        source.problem = null
        model.onOpen()
        assertNull(model.state.value.failure)
        assertEquals(2, model.state.value.channels?.size)
    }
}
