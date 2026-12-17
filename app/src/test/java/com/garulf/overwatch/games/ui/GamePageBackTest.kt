package com.garulf.overwatch.games.ui

import android.app.Application
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.PAGE_MORE_TAG
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.pageTileTag
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.split.SPLIT_STOP_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GamePageBackTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var pops = 0
    private lateinit var viewModel: GameViewModel

    private val opened = mutableStateOf<Page?>(null)

    private fun render(
        host: FakeHost,
        packages: PackageCheck = PackageCheck { true },
        key: String = "steam:440",
        steam: FakeSteam = FakeSteam(listOf(tf2)),
        launches: List<LaunchStat> = emptyList(),
        display: DisplaySettings? = null,
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        viewModel = GameViewModel(
            key, ProfileId("owner"), GameLibrary(steam, host, Dispatchers.Unconfined), host, FakeDefaults(), launcher, packages,
            compute = Dispatchers.Unconfined,
            launchStats = flowOf(launches),
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                BackHandler { pops++ }
                val holder = rememberSaveableStateHolder()
                if (opened.value == null) holder.SaveableStateProvider(key) {
                    if (display == null) GamePage(viewModel, loader, onOpenPage = { opened.value = it })
                    else LauncherDisplay(display) {
                        WithFooter { GamePage(viewModel, loader, onOpenPage = { opened.value = it }) }
                    }
                }
            }
        }
        compose.waitUntil(5000) { viewModel.state.value.entry != null }
        compose.waitForIdle()
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun startWaking(host: FakeHost) {
        host.wakeGate = CompletableDeferred()
        compose.runOnUiThread { viewModel.play() }
        compose.waitForIdle()
        assertTrue(viewModel.state.value.waking)
    }

    @Test
    fun backClosesPropertiesThenCancelsWakeThenPops() {
        val host = FakeHost(HostState.Asleep)
        render(host)
        startWaking(host)
        compose.runOnUiThread { viewModel.runAction(GameAction.PROPERTIES) }
        compose.waitForIdle()
        assertTrue(viewModel.state.value.showProperties)
        back()
        assertFalse(viewModel.state.value.showProperties)
        assertTrue(viewModel.state.value.waking)
        assertEquals(0, pops)
        back()
        assertFalse(viewModel.state.value.waking)
        assertEquals(0, pops)
        back()
        assertEquals(1, pops)
    }

    @Test
    fun backCancelsWakeThenPops() {
        val host = FakeHost(HostState.Asleep)
        render(host)
        startWaking(host)
        back()
        assertFalse(viewModel.state.value.waking)
        assertEquals(0, pops)
        back()
        assertEquals(1, pops)
    }

    @Test
    fun backWithNothingOpenPops() {
        render(FakeHost(awake))
        back()
        assertEquals(1, pops)
    }

    @Test
    fun choosingPropertiesTrapsFocusInThePanel() {
        render(FakeHost(awake))
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        openProperties()
        assertTrue(viewModel.state.value.showProperties)
        compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertIsFocused()
        listOf(Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight, Key.DirectionDown).forEach { key ->
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
            compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertIsFocused()
        }
    }

    private fun openProperties() {
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Properties...").performClick()
        compose.waitForIdle()
    }

    @Test
    fun backClosesModalNotWake() {
        val host = FakeHost(HostState.Asleep)
        render(host)
        startWaking(host)
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        back()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        assertTrue(viewModel.state.value.waking)
        assertEquals(0, pops)
    }

    @Test
    fun propertiesFromGearClosesModalFirst() {
        render(FakeHost(awake))
        openProperties()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertIsFocused()
        back()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    @Test
    fun hostAppsWithoutHistorySkipActivityAndBackRetracesFocus() {
        val desktop = HostApp("42", "Desktop", true)
        render(FakeHost(awake, initialApps = listOf(tf2App, desktop)), key = "hostapp:desktop")
        compose.waitUntil(5000) { viewModel.state.value.sections.isNotEmpty() }
        compose.onNodeWithText("Desktop").assertIsDisplayed()
        compose.onNodeWithContentDescription("Desktop").assertDoesNotExist()
        compose.onNodeWithText("Moonlight session").assertIsDisplayed()
        compose.onNodeWithText("Supported by app").assertIsDisplayed()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertDoesNotExist()
        compose.onNodeWithText("ACTIVITY").assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithText("GAME INFO").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("game-tab-RELATED").assertIsFocused().assertIsSelected()
        compose.onNodeWithText("More on this PC").assertIsDisplayed()
        press(Key.DirectionDown)
        compose.onNodeWithTag(pageTileTag("host", "steam:440")).assertIsFocused()
        back()
        compose.onNodeWithTag("game-tab-RELATED").assertIsFocused()
        back()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        assertEquals(0, pops)
    }

    @Test
    fun switchingOnFocusKeepsSteamTimeAndProfileLaunchesSeparate() {
        val steam = FakeSteam(listOf(tf2))
        steam.infos.value = mapOf(440 to SteamStoreInfo(440, description = "Nine classes", developers = listOf("Valve")))
        render(FakeHost(awake), steam = steam, launches = listOf(LaunchStat("owner", "steam:440", 1234, 12)))
        compose.waitUntil(5000) { viewModel.state.value.store != null }
        compose.onNodeWithText("Nine classes").assertIsDisplayed()
        compose.onNodeWithTag("game-tab-RELATED").assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithText("GAME INFO").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("ACTIVITY").assertIsSelected().assertIsFocused()
        compose.onNodeWithText("Nine classes").assertDoesNotExist()
        compose.onNodeWithText("3.6 hours").assertIsDisplayed()
        compose.onNodeWithText("On this TV").assertIsDisplayed()
        compose.onNodeWithText("12").assertIsDisplayed()
        press(Key.DirectionUp)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("ACTIVITY").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Valve").assertIsDisplayed()
    }

    @Test
    fun relatedTabAndBothRowsFitAboveTheFooterAtLargeScale() {
        val steam = FakeSteam(listOf(tf2, portalGame, SteamGame(400, "Portal", 10, 0, null), SteamGame(500, "Half-Life", 5, 0, null)))
        val tags = listOf(SteamTagWeight(1, 100))
        val valve = listOf("Valve")
        steam.infos.value = mapOf(
            440 to SteamStoreInfo(440, developers = valve, tags = tags),
            620 to SteamStoreInfo(620, developers = valve, tags = tags),
            400 to SteamStoreInfo(400, developers = valve),
            500 to SteamStoreInfo(500, developers = valve),
        )
        render(FakeHost(awake), steam = steam, display = DisplaySettings(uiScale = 110, autoUiScale = false))
        compose.waitUntil(5000) { viewModel.state.value.sections.size == 2 }
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        val tab = compose.onNodeWithTag("game-tab-RELATED").assertIsFocused()
        assertTrue(tab.getUnclippedBoundsInRoot().top >= 0.dp)
        press(Key.DirectionDown)
        compose.onNodeWithTag(pageTileTag("similar", "steam:620")).assertIsFocused()
        press(Key.DirectionDown)
        val card = compose.onNodeWithTag(pageTileTag("developer", "steam:400")).assertIsFocused().getUnclippedBoundsInRoot()
        assertTrue(card.bottom <= compose.onNodeWithTag(FOOTER_TAG).getUnclippedBoundsInRoot().top)
        assertEquals(GAME_ASPECT, (card.bottom - card.top) / (card.right - card.left), 0.02f)
    }

    @Test
    fun relatedGameReturnsToTheSameTile() {
        val desktop = HostApp("42", "Desktop", true)
        val player = HostApp("43", "Music", false)
        render(FakeHost(awake, initialApps = listOf(tf2App, desktop, player)), key = "hostapp:desktop")
        compose.waitUntil(5000) { viewModel.state.value.sections.isNotEmpty() }
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        val tile = compose.onNodeWithTag(pageTileTag("host", "steam:440"))
        tile.assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(Page.Game("steam:440"), opened.value)
        compose.runOnUiThread { opened.value = null }
        compose.waitForIdle()
        tile.assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag("game-tab-RELATED").assertIsFocused()
    }

    @Test
    fun noEmptyTabsOrDeadEndsForAnUnplayedGameWithoutDetails() {
        val steam = FakeSteam(listOf(tf2.copy(lastPlayedAt = null, playtimeForeverMin = 0, playtime2WeeksMin = 0)))
        render(FakeHost(awake, initialApps = emptyList()), steam = steam)
        compose.onNodeWithTag("game-tab-INFO").assertDoesNotExist()
        compose.onNodeWithTag("game-tab-ACTIVITY").assertDoesNotExist()
        compose.onNodeWithTag("game-tab-RELATED").assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    @Test
    fun steamGameWithADateShowsLastPlayed() {
        render(FakeHost(awake))
        compose.onNodeWithText("LAST PLAYED").assertExists()
    }

    @Test
    fun gameWithTwoTargetsShowsTheChevron() {
        render(FakeHost(awake))
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertExists()
    }

    @Test
    fun gameWithOneTargetHasNoChevron() {
        render(FakeHost(awake), PackageCheck { it == MOONLIGHT_PACKAGE })
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertExists()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertExists()
    }

    @Test
    fun idleGameHasNoStopButton() {
        render(FakeHost(awake))
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsDisplayed()
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertDoesNotExist()
    }

    @Test
    fun stopButtonAsksThenStopsAndFocusFallsBackToTheButton() {
        val host = FakeHost(tf2Running)
        render(host)
        compose.onNodeWithText("Resume").assertIsDisplayed()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        press(Key.DirectionRight)
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertIsFocused()
        compose.onNodeWithTag(SPLIT_STOP_TAG).performClick()
        compose.onNodeWithText("Exit game?").assertIsDisplayed()
        compose.onNodeWithText("Unsaved game data may be lost.").assertIsDisplayed()
        compose.onNodeWithText("Confirm").performClick()
        compose.waitForIdle()
        assertEquals(1, host.stopCalls)
        compose.onNodeWithText("Exit game?").assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    @Test
    fun cancellingTheExitQuestionKeepsTheGame() {
        val host = FakeHost(tf2Running)
        render(host)
        compose.onNodeWithTag(SPLIT_STOP_TAG).performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Exit game?").assertDoesNotExist()
        assertEquals(0, host.stopCalls)
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertIsDisplayed()
        assertEquals(0, pops)
    }

    @Test
    fun gameEndingElsewhereMovesFocusOffTheStopButton() {
        val host = FakeHost(tf2Running)
        render(host)
        compose.onNodeWithTag(SPLIT_STOP_TAG).requestFocus()
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertIsFocused()
        host.hostState.value = awake
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_STOP_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }
}
