package com.garulf.overwatch.games.ui

import android.app.Application
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AndroidGamePageTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val game = NativeGame(LaunchableApp("local.portal", "Main", "Portal 2", true, isGame = true))
    private val launched = mutableListOf<String>()
    private val options = TileOptions()
    private var pops = 0
    private lateinit var viewModel: AndroidGameViewModel

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        viewModel = AndroidGameViewModel(game.app.packageName, flowOf(listOf(game))) { launched += it.packageName; LaunchResult.Started }
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                BackHandler { pops++ }
                CompositionLocalProvider(LocalTileOptions provides options) { AndroidGamePage(viewModel, loader) }
            }
        }
        compose.waitUntil(5000) { viewModel.state.value.game != null }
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

    @Test
    fun opensOnPlayAndOnlyLaunchesWhenPressed() {
        render()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        compose.onNodeWithText("Play").assertExists()
        compose.onNodeWithText("On this TV").assertExists()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        assertTrue(launched.isEmpty())
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf("local.portal"), launched)
    }

    @Test
    fun holdingPlayOffersArtworkAndBackReturnsToPlayWithoutLaunching() {
        render()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(android.view.ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onNodeWithText(CHANGE_ARTWORK).assertIsFocused()
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        back()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        assertTrue(launched.isEmpty())
        assertEquals(0, pops)
    }

    @Test
    fun gearOpensArtworkForThisGame() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.onNodeWithText(CHANGE_ARTWORK).performClick()
        compose.waitForIdle()
        assertEquals(TileItem(game), options.item)
        assertTrue(options.editing)
        assertTrue(launched.isEmpty())
    }

    @Test
    fun propertiesOpenFromTheGearAndBackReturnsToPlay() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Properties...").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertIsFocused()
        compose.onNodeWithText("local.portal").assertExists()
        back()
        assertEquals(0, pops)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        back()
        assertEquals(1, pops)
    }
}
