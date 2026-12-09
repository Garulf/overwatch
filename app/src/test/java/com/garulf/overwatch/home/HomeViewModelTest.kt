package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.weather.WeatherState
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val plex = LaunchableApp("com.plexapp.android", "Plex.Main", "Plex", isLeanback = true)
    private val termux = LaunchableApp("com.termux", "Termux.Main", "Termux", isLeanback = false)

    private val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(plex, termux))
    private val stats = MutableStateFlow<List<LaunchStat>>(emptyList())
    private val prefs = MutableStateFlow<List<AppPref>>(emptyList())
    private val weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS))
    private val lowEffects = MutableStateFlow(false)
    private var launchResult: LaunchResult = LaunchResult.Started

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private var appRefreshes = 0

    private fun viewModel() = HomeViewModel(
        apps = apps,
        launchStats = stats,
        appPrefs = prefs,
        weather = weather,
        lowEffects = lowEffects,
        launchApp = { launchResult },
        refreshWeather = {},
        refreshApps = { appRefreshes++ },
        zone = { ZoneOffset.UTC },
    )

    private fun TestScope.subscribed(vm: HomeViewModel) = vm.also {
        backgroundScope.launch(Dispatchers.Main) { it.state.collect {} }
        runCurrent()
    }

    @Test
    fun shelfUpdatesWhenAppRemoved() = runTest {
        val vm = subscribed(viewModel())
        assertEquals(listOf(plex, termux), vm.state.value.shelf?.map { it.app })

        apps.value = listOf(plex)
        runCurrent()

        assertEquals(listOf(plex), vm.state.value.shelf?.map { it.app })
    }

    @Test
    fun notFoundShowsMessage() = runTest {
        launchResult = LaunchResult.NotFound
        val vm = subscribed(viewModel())

        vm.launch(ShelfEntry(termux, lastLaunchedAt = null, pinned = false))
        runCurrent()
        assertEquals("That app is no longer installed.", vm.state.value.message)

        advanceTimeBy(3_001)
        runCurrent()
        assertNull(vm.state.value.message)
    }

    @Test
    fun onStartedRunsOnlyWhenTheAppStarts() = runTest {
        val vm = subscribed(viewModel())
        val entry = ShelfEntry(termux, lastLaunchedAt = null, pinned = false)
        var started = 0

        launchResult = LaunchResult.NotFound
        vm.launch(entry) { started++ }
        runCurrent()
        assertEquals(0, started)

        launchResult = LaunchResult.Started
        vm.launch(entry) { started++ }
        runCurrent()
        assertEquals(1, started)
    }

    @Test
    fun resumeRefreshesAppsWhileTheListIsMissing() = runTest {
        apps.value = null
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(1, appRefreshes)
    }

    @Test
    fun resumeLeavesLoadedAppsAlone() = runTest {
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(0, appRefreshes)
    }

    @Test
    fun statLineUsesLastOpened() {
        val now = Instant.parse("2026-12-08T15:00:00Z")
        val opened = now.minus(Duration.ofHours(2)).toEpochMilli()
        val entry = ShelfEntry(plex, lastLaunchedAt = opened, pinned = false)
        assertEquals("LAST OPENED 2 HRS AGO", viewModel().statLine(entry, now))
    }
}
