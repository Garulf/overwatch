package com.garulf.overwatch.games.ui

import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.shelf.LaunchResult
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidGameViewModelTest {
    private val asphalt = NativeGame(LaunchableApp("com.gameloft.asphalt", "Main", "Asphalt 9", true, isGame = true), lastPlayedAt = 1000L)
    private val installed = MutableStateFlow<List<NativeGame>?>(listOf(asphalt))
    private val launched = mutableListOf<String>()
    private var result: LaunchResult = LaunchResult.Started
    private val created = mutableListOf<AndroidGameViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        packageName: String = asphalt.app.packageName,
        launch: suspend (LaunchableApp) -> LaunchResult = { launched += it.packageName; result },
    ): AndroidGameViewModel {
        val viewModel = AndroidGameViewModel(packageName, installed, launch)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        created += viewModel
        return viewModel
    }

    @Test
    fun opensWithAPlayButtonAndDoesNotLaunchByItself() = runTest {
        val viewModel = viewModel()
        val state = viewModel.state.first { it.game != null }
        assertEquals(asphalt, state.game)
        assertEquals("Play", state.button?.label)
        assertEquals(AndroidGameOption.THIS_TV, state.button?.default)
        assertTrue(launched.isEmpty())
    }

    @Test
    fun playLaunchesTheApp() = runTest {
        val viewModel = viewModel()
        viewModel.state.first { it.game != null }
        viewModel.play()
        assertEquals(listOf("com.gameloft.asphalt"), launched)
    }

    @Test
    fun aSecondPressWhileStartingDoesNotLaunchTwice() = runTest {
        val gate = CompletableDeferred<LaunchResult>()
        val viewModel = viewModel(launch = { launched += it.packageName; gate.await() })
        viewModel.state.first { it.game != null }
        viewModel.play()
        viewModel.play()
        gate.complete(LaunchResult.Started)
        assertEquals(1, launched.size)
    }

    @Test
    fun anAppThatWontStartSaysItIsNotInstalled() = runTest {
        result = LaunchResult.NotFound
        val viewModel = viewModel()
        viewModel.state.first { it.game != null }
        viewModel.play()
        assertEquals(APP_NOT_INSTALLED_MESSAGE, viewModel.state.first { it.message != null }.message)
    }

    @Test
    fun saysNothingWhileTheAppListLoads() = runTest {
        installed.value = null
        val viewModel = viewModel()
        val state = viewModel.state.value
        assertNull(state.game)
        assertNull(state.message)
        assertNull(state.button)
    }

    @Test
    fun aGameNoLongerInstalledSaysSoOnceTheListHasLoaded() = runTest {
        installed.value = emptyList()
        val viewModel = viewModel()
        val state = viewModel.state.first { it.message != null }
        assertEquals(GAME_GONE_MESSAGE, state.message)
        viewModel.play()
        assertTrue(launched.isEmpty())
    }

    @Test
    fun propertiesOpenFromTheGearAndClose() = runTest {
        val viewModel = viewModel()
        viewModel.state.first { it.game != null }
        viewModel.runAction(AndroidGameAction.PROPERTIES)
        assertTrue(viewModel.state.first { it.showProperties }.showProperties)
        viewModel.closeProperties()
        assertFalse(viewModel.state.first { !it.showProperties }.showProperties)
    }

    @Test
    fun propertiesListThePackageAndLastPlayed() {
        val rows = androidGamePropertyRows(asphalt.copy(lastPlayedAt = null), Instant.EPOCH, ZoneOffset.UTC)
        assertEquals(listOf("Package" to "com.gameloft.asphalt", "Last played" to "Never"), rows)
    }
}
