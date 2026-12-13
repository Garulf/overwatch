package com.garulf.overwatch.games.ui

import com.garulf.overwatch.ui.footer.WithFooter
import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GamesScreenFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var host = FakeHost(HostState.Asleep, canWakeNow = true)

    private lateinit var viewModel: GamesViewModel

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private val played = mutableListOf<String>()
    private val local = NativeGame(LaunchableApp("local.portal", "Main", "Portal 2", true, isGame = true))

    private fun render(
        installed: List<NativeGame> = emptyList(),
        steam: FakeSteam = FakeSteam(listOf(tf2, portalGame)),
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        viewModel = GamesViewModel(
            ProfileId("owner"), GameLibrary(steam, host), steam, host, launcher,
            installed = flowOf(installed),
            launchApp = { played += it.packageName; LaunchResult.Started },
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                WithFooter { GamesScreen(viewModel, loader, overlayOpen = false, onOpenMenu = {}, onOpenPage = {}, onSetUpSteam = {}) }
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun wakePillHandsFocusToTheGridBeforeItUnmounts() {
        render()
        compose.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        compose.onNodeWithTag(WAKE_PC_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, host.wakeOnlyCalls)
        assertEquals(HostState.Waking, host.hostState.value)
        compose.onNodeWithTag(WAKE_PC_TAG).assertDoesNotExist()
        compose.onNodeWithTag(gameTag("steam:620")).assertIsFocused()
    }

    @Test
    fun wakeFromAnEmptyFilterKeepsFocusOnThePills() {
        host = FakeHost(HostState.Asleep, canWakeNow = true, initialApps = emptyList())
        render()
        compose.runOnUiThread { viewModel.setFilter(GameFilter.STREAMS) }
        compose.waitForIdle()
        compose.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(HostState.Waking, host.hostState.value)
        compose.onNodeWithTag(WAKE_PC_TAG).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.STREAMS.label).assertIsFocused()
    }

    @Test
    fun hostWakingOnItsOwnMovesFocusFromThePillToTheGrid() {
        render()
        compose.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        compose.runOnUiThread { host.hostState.value = awake }
        compose.waitForIdle()
        compose.onNodeWithTag(WAKE_PC_TAG).assertDoesNotExist()
        compose.onNodeWithTag(gameTag("steam:620")).assertIsFocused()
    }

    @Test
    fun hostWakingOnItsOwnOverAnEmptyFilterMovesFocusToThePills() {
        host = FakeHost(HostState.Asleep, canWakeNow = true, initialApps = emptyList())
        render()
        compose.runOnUiThread { viewModel.setFilter(GameFilter.STREAMS) }
        compose.waitForIdle()
        compose.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        compose.runOnUiThread { host.hostState.value = awake }
        compose.waitForIdle()
        compose.onNodeWithTag(WAKE_PC_TAG).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.STREAMS.label).assertIsFocused()
    }

    @Test
    fun focusingAPillSelectsItsFilter() {
        render()
        compose.onNodeWithText(GameFilter.RECENT.label).requestFocus()
        compose.waitForIdle()
        assertEquals(GameFilter.RECENT, viewModel.state.value.filter)
        compose.onNodeWithText(GameFilter.RECENT.label).assertIsSelected()
        press(Key.DirectionLeft)
        assertEquals(GameFilter.STREAMS, viewModel.state.value.filter)
    }

    @Test
    fun upFromTheFirstRowReturnsToTheSelectedPill() {
        render()
        compose.onNodeWithText(GameFilter.RECENT.label).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(gameTag("steam:440")).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithText(GameFilter.RECENT.label).assertIsFocused()
        assertEquals(GameFilter.RECENT, viewModel.state.value.filter)
    }

    @Test
    fun installedGameIsPlayableWithNoSteamOrGamingPc() {
        host = FakeHost(HostState.NotSetUp, initialApps = null)
        render(listOf(local), FakeSteam(null, SteamStatus.NotSetUp))
        compose.onNodeWithTag(gameTag(local.key)).assertExists()
        compose.onNodeWithTag(SET_UP_STEAM_TAG).assertExists()
        compose.onNodeWithText(GameFilter.STREAMS.label).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.INSTALLED.label).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithTag(gameTag(local.key)).assertIsFocused()
        compose.onNodeWithText("PLAY").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf("local.portal"), played)
        assertEquals(0, host.wakeCalls)
        compose.onNodeWithText("Moonlight").assertDoesNotExist()
    }

    @Test
    fun onlyDirectStreamsHaveBadgesEvenWhenUnfocused() {
        host = FakeHost(awake, initialApps = listOf(tf2App, HostApp("8", "Steam Big Picture", false), HostApp("9", "Doom", false)))
        render(listOf(local))
        compose.onNodeWithTag(gameTag(local.key)).requestFocus()
        compose.onNodeWithTag(gameTag("steam:620")).assertExists()
        compose.onNodeWithTag(gameTag("steam:440")).assertExists()
        compose.onAllNodesWithText("Moonlight").assertCountEquals(3)
        compose.onNodeWithTag(gameTag("steam:440")).requestFocus()
        compose.onAllNodesWithText("Moonlight").assertCountEquals(3)
    }

    @Test
    fun gamesOfferSearchAndOpenAFocusedCard() {
        render()
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithTag(gameTag("steam:620")).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("OPEN").assertExists()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
    }
}
