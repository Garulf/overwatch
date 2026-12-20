package com.garulf.overwatch.home

import android.app.Application
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SwitcherControlsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val app = ShelfEntry(LaunchableApp("com.example.tv", "Main", "TV", true), 3L, true)
    private val game = ShelfEntry(LaunchableApp("com.example.game", "Main", "Game", true, isGame = true), 2L, true)
    private val steam = GameShelfEntry(steamEntry(620), 1L)
    private val picks = mutableListOf<ShelfItem>()
    private var closed = 0

    private fun render(access: SettingsAccess = SettingsAccess.Open) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val loader = ImageLoader.Builder(compose.activity).build()
        val state = HomeUiState(listOf(app, game, steam), WeatherState(null, null, TemperatureUnit.CELSIUS), false, null)
        compose.setContent {
            OverwatchTheme {
                SwitcherContent(state, loader, access, close = { closed++ }) { picks += it }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun holdOpensTheHighlightedAndroidGamesSettingsWithoutLaunchingOnRelease() {
        render()
        compose.onNodeWithText("FORCE STOP…").assertExists()
        tap(Key.DirectionCenter)
        tap(Key.DirectionRight)
        compose.onNodeWithText("FORCE STOP…").assertExists()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()

        val intent = shadowOf(compose.activity.application).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:com.example.game", intent.dataString)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(1, closed)
        assertEquals(listOf(app), picks)
    }

    @Test fun steamHasNoForceStopAction() {
        render()
        tap(Key.DirectionRight)
        tap(Key.DirectionRight)
        assertOpenOnly(steam)
    }

    @Test fun deviceLockKeepsAppsLaunchableWithoutExposingSettings() {
        render(SettingsAccess(SettingsLocks(), ownerPresent = false, personAllowed = false))
        assertOpenOnly(app)
    }

    private fun assertOpenOnly(item: ShelfItem) {
        compose.onNodeWithText("FORCE STOP…").assertDoesNotExist()
        compose.onNode(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).assertDoesNotExist()
        tap(Key.DirectionCenter)
        assertEquals(listOf(item), picks)
        assertEquals(0, closed)
    }
}
