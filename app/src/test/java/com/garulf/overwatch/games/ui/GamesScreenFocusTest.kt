package com.garulf.overwatch.games.ui

import com.garulf.overwatch.ui.footer.WithFooter
import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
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

    private val opened = mutableListOf<Page>()
    private val local = NativeGame(LaunchableApp("local.portal", "Main", "Portal 2", true, isGame = true))

    private fun render(
        installed: List<NativeGame> = emptyList(),
        steam: FakeSteam = FakeSteam(listOf(tf2, portalGame)),
        lists: GameLists = GameLists(),
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        viewModel = GamesViewModel(
            ProfileId("owner"), GameLibrary(steam, host, Dispatchers.Unconfined, lists = { flowOf(lists) }), steam, host, launcher,
            workDispatcher = Dispatchers.Unconfined,
            installed = flowOf(installed),
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                WithFooter { GamesScreen(viewModel, loader, overlayOpen = false, onOpenMenu = {}, onOpenPage = { opened += it }, onSetUpSteam = {}) }
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun offlineWithoutSavedGamesExplainsTheProblemAndFocusesAllGames() {
        host = FakeHost(HostState.NotSetUp, initialApps = null)
        val steam = FakeSteam(null, SteamStatus.Loading)
        render(steam = steam)
        compose.onNodeWithText("Loading games…").assertIsDisplayed()
        compose.runOnUiThread { steam.status.value = SteamStatus.Unreachable }
        compose.waitUntil(5000) { viewModel.state.value.steam == SteamStatus.Unreachable }
        compose.waitForIdle()
        compose.onNodeWithText("Loading games…").assertDoesNotExist()
        compose.onNodeWithText("Couldn't reach Steam.").assertIsDisplayed()
        compose.onNodeWithText(GameFilter.ALL.label).assertIsFocused()
    }

    @Test
    fun emptyFiltersExplainTheGapAndKeepFocusOnTheTabs() {
        host = FakeHost(HostState.NotSetUp, initialApps = null)
        render(steam = FakeSteam(listOf(portalGame)))
        compose.onNodeWithTag(gameTag("steam:620")).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithText(GameFilter.ALL.label).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithText(GameFilter.STREAMS.label).assertIsFocused().assertIsSelected()
        compose.onNodeWithText("No games available to stream from your PC.").assertIsDisplayed()
        press(Key.DirectionDown)
        compose.onNodeWithText(GameFilter.STREAMS.label).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText(GameFilter.RECENT.label).assertIsFocused().assertIsSelected()
        compose.onNodeWithText("No games played in the last two weeks.").assertIsDisplayed()
        compose.onNodeWithText("No games available to stream from your PC.").assertDoesNotExist()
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
    fun returningFromAllGamesKeepsTheSecondColumn() {
        render()
        val second = compose.onNodeWithTag(gameTag("steam:440"))
        compose.onNodeWithTag(gameTag("steam:620")).requestFocus()
        press(Key.DirectionRight)
        second.assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText(GameFilter.ALL.label).assertIsFocused()
        press(Key.DirectionDown)
        second.assertIsFocused()
        assertEquals(emptyList<Page>(), opened)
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
        press(Key.DirectionCenter)
        compose.onNodeWithTag(gameTag("steam:440")).assertIsFocused()
    }

    @Test
    fun installedGameOpensItsPageWithNoSteamOrGamingPc() {
        host = FakeHost(HostState.NotSetUp, initialApps = null)
        render(listOf(local), FakeSteam(null, SteamStatus.NotSetUp))
        compose.onNodeWithTag(gameTag(local.key)).assertExists()
        compose.onNodeWithTag(SET_UP_STEAM_TAG).assertExists()
        compose.onNodeWithText(GameFilter.STREAMS.label).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.INSTALLED.label).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithTag(gameTag(local.key)).assertIsFocused()
        compose.onNodeWithText("OPEN").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.AndroidGame("local.portal")), opened)
        assertEquals(0, host.wakeCalls)
        compose.onNodeWithContentDescription("Moonlight").assertDoesNotExist()
    }

    @Test
    fun onlyDirectStreamsHaveBadgesEvenWhenUnfocused() {
        host = FakeHost(awake, initialApps = listOf(tf2App, HostApp("8", "Steam Big Picture", false), HostApp("9", "Doom", false)))
        render(listOf(local))
        compose.onNodeWithTag(gameTag(local.key)).requestFocus()
        compose.onNodeWithTag(gameTag("steam:620")).assertExists()
        compose.onNodeWithTag(gameTag("steam:440")).assertExists()
        compose.onAllNodesWithContentDescription("Moonlight").assertCountEquals(3)
        compose.onNodeWithTag(gameTag("steam:440")).requestFocus()
        compose.onAllNodesWithContentDescription("Moonlight").assertCountEquals(3)
    }

    @Test
    fun favoritesAndHiddenCanBeBrowsedFromTheTabRow() {
        render(
            installed = listOf(local),
            lists = GameLists(favorites = setOf(local.key), hidden = setOf("steam:440")),
        )
        compose.onNodeWithTag(gameTag("steam:440")).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.FAVORITES.label).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(gameTag(local.key)).assertExists()
        compose.onNodeWithTag(gameTag("steam:620")).assertDoesNotExist()
        press(Key.DirectionRight)
        compose.onNodeWithText(GameFilter.HIDDEN.label).assertIsSelected()
        press(Key.DirectionDown)
        compose.onNodeWithTag(gameTag("steam:440")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Game("steam:440")), opened)
    }

    @Test
    fun gamesOfferSearchOpenAndOptionsOnAFocusedCard() {
        render()
        compose.onNodeWithText(GameFilter.FAVORITES.label).assertDoesNotExist()
        compose.onNodeWithText(GameFilter.HIDDEN.label).assertDoesNotExist()
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithTag(gameTag("steam:620")).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("OPEN").assertExists()
        compose.onNodeWithText("OPTIONS").assertExists()
    }
}
