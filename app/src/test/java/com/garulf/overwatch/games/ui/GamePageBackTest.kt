package com.garulf.overwatch.games.ui

import android.app.Application
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.ui.PAGE_MORE_TAG
import com.garulf.overwatch.ui.pageTileTag
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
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

    private fun render(host: FakeHost, packages: PackageCheck = PackageCheck { true }, key: String = "steam:440") {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        viewModel = GameViewModel(
            key, ProfileId("owner"), GameLibrary(FakeSteam(listOf(tf2)), host), host, FakeDefaults(), launcher, packages,
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                BackHandler { pops++ }
                GamePage(viewModel, loader)
            }
        }
        compose.waitForIdle()
    }

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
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
    fun moonlightShowsSessionInfoAndDownOpensOtherHostApps() {
        val desktop = HostApp("42", "Desktop", true)
        render(FakeHost(awake, initialApps = listOf(tf2App, desktop)), key = "hostapp:desktop")
        compose.waitUntil(5000) { viewModel.state.value.sections.isNotEmpty() }
        compose.onNodeWithText("Moonlight session").assertIsDisplayed()
        compose.onNodeWithText("Supported by app").assertIsDisplayed()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertIsDisplayed()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithTag(pageTileTag("host", "steam:440")).assertIsFocused()
        back()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        assertEquals(0, pops)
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
}
