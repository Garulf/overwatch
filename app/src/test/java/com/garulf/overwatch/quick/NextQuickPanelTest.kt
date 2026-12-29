package com.garulf.overwatch.quick

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextQuickPanelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun focusMovesBetweenTheTabsAndTheirRows() {
        show()
        compose.onNodeWithText("Launcher sounds").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Weather").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Set your location in Settings").assertIsFocused()
    }

    private fun show() {
        val shell = ShellViewModel(flowOf(false))
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings(interfaceStyle = InterfaceStyle.NEXT)) {
                    ShellScreen(viewModel = shell, home = {}, apps = {}, settings = {}, search = {}, power = {}, quickAccess = { tab ->
                        QuickAccessPanel(
                            initialTab = tab,
                            weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                            lowEffects = false,
                            onLowEffects = {},
                            onOpenSettings = {},
                            onLaunchSettings = {},
                        )
                    })
                }
            }
        }
        compose.runOnIdle { shell.dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS)) }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
