package com.garulf.overwatch.apps

import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.apps.ui.ORDER_SAVE_DEBOUNCE_MS
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.DEFAULT_MESSAGE_MS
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
class AppsViewModelTest {
    private val plex = LaunchableApp("com.plexapp.android", "Plex.Main", "Plex", isLeanback = true)
    private val termux = LaunchableApp("com.termux", "Termux.Main", "Termux", isLeanback = false)
    private val moonlight = LaunchableApp("com.limelight", "Game", "Moonlight", isLeanback = true)

    private val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(plex, termux, moonlight))
    private val stats = MutableStateFlow<List<LaunchStat>>(emptyList())
    private val prefs = MutableStateFlow<List<AppPref>>(emptyList())
    private val storedOrder = MutableStateFlow(AppOrder.A_TO_Z)
    private var launchResult: LaunchResult = LaunchResult.Started

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(profileId: String = "owner") = AppsViewModel(
        apps = apps,
        launchStats = stats,
        appPrefs = prefs,
        storedOrder = storedOrder,
        saveOrder = { storedOrder.value = it },
        savePrefs = { changed ->
            prefs.value = prefs.value.filter { old -> changed.none { it.packageName == old.packageName } } + changed
        },
        launchApp = { launchResult },
        profileId = profileId,
    )

    private fun TestScope.subscribed(vm: AppsViewModel) = vm.also {
        backgroundScope.launch(Dispatchers.Main) { it.apps.collect {} }
        backgroundScope.launch(Dispatchers.Main) { it.order.collect {} }
        backgroundScope.launch(Dispatchers.Main) { it.pinned.collect {} }
        backgroundScope.launch(Dispatchers.Main) { it.message.collect {} }
        runCurrent()
    }

    @Test
    fun aRestoredOrderShowsAfterTheChosenOneWasSaved() = runTest {
        val vm = subscribed(viewModel())
        vm.setOrder(AppOrder.MOST_USED)
        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS + 1)
        runCurrent()
        assertEquals(AppOrder.MOST_USED, vm.order.value)

        storedOrder.value = AppOrder.A_TO_Z
        runCurrent()
        assertEquals(AppOrder.A_TO_Z, vm.order.value)
    }

    @Test
    fun aRestoredOrderShowsAfterTheChoiceWentBackToTheStoredOrder() = runTest {
        val vm = subscribed(viewModel())
        vm.setOrder(AppOrder.MOST_USED)
        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS / 2)
        vm.setOrder(AppOrder.A_TO_Z)
        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS + 1)
        runCurrent()

        storedOrder.value = AppOrder.MOST_USED
        runCurrent()
        assertEquals(AppOrder.MOST_USED, vm.order.value)
    }

    @Test
    fun orderPersists() = runTest {
        val vm = subscribed(viewModel())
        assertEquals(AppOrder.A_TO_Z, vm.order.value)

        vm.setOrder(AppOrder.MOST_USED)
        runCurrent()
        assertEquals(AppOrder.MOST_USED, vm.order.value)
        assertEquals(AppOrder.A_TO_Z, storedOrder.value)

        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS + 1)
        runCurrent()

        assertEquals(AppOrder.MOST_USED, storedOrder.value)
        assertEquals(AppOrder.MOST_USED, vm.order.value)
    }

    @Test
    fun passingOverSeveralOrdersSavesOnlyTheLastOne() = runTest {
        val saved = mutableListOf<AppOrder>()
        val vm = subscribed(
            AppsViewModel(apps, stats, prefs, storedOrder, { saved += it; storedOrder.value = it }, {}, { launchResult }, "owner"),
        )

        vm.setOrder(AppOrder.MOST_USED)
        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS / 2)
        vm.setOrder(AppOrder.A_TO_Z)
        advanceTimeBy(ORDER_SAVE_DEBOUNCE_MS + 1)
        runCurrent()

        assertEquals(listOf(AppOrder.A_TO_Z), saved)
        assertEquals(AppOrder.A_TO_Z, vm.order.value)
    }

    @Test
    fun togglePinPinsThenUnpins() = runTest {
        val vm = subscribed(viewModel())

        vm.togglePin(moonlight)
        runCurrent()
        assertEquals(listOf(moonlight.packageName), vm.pinned.value)

        vm.togglePin(moonlight)
        runCurrent()
        assertEquals(emptyList<String>(), vm.pinned.value)
    }

    @Test
    fun prefsWrittenForGivenProfile() = runTest {
        val vm = subscribed(viewModel(profileId = "p00000001"))

        vm.togglePin(moonlight)
        runCurrent()

        assertEquals(listOf(AppPref("p00000001", moonlight.packageName, pinned = true, hidden = false, pinOrder = 0)), prefs.value)
    }

    @Test
    fun hideRemovesFromApps() = runTest {
        val vm = subscribed(viewModel())

        vm.hide(termux)
        runCurrent()

        assertEquals(listOf(moonlight, plex), vm.apps.value)
    }

    @Test
    fun moveReordersPinned() = runTest {
        val vm = subscribed(viewModel())
        vm.togglePin(plex)
        runCurrent()
        vm.togglePin(moonlight)
        runCurrent()

        vm.move(moonlight, -1)
        runCurrent()

        assertEquals(listOf(moonlight.packageName, plex.packageName), vm.pinned.value)
    }

    @Test
    fun notFoundShowsMessage() = runTest {
        launchResult = LaunchResult.NotFound
        val vm = subscribed(viewModel())

        vm.launch(termux)
        runCurrent()
        assertEquals("That app is no longer installed.", vm.message.value)

        advanceTimeBy(DEFAULT_MESSAGE_MS + 1)
        runCurrent()
        assertNull(vm.message.value)
    }
}
