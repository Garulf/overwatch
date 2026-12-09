package com.garulf.overwatch.quick

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.Overlay
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class QuickAccessFocusTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val viewModel = ShellViewModel(flowOf(false))

    private fun setShell() = rule.setContent {
        BackHandler { viewModel.dispatch(ShellEvent.Back) }
        ShellScreen(
            viewModel = viewModel,
            home = {},
            apps = {},
            settings = {},
            quickAccess = { tab ->
                QuickAccessPanel(
                    initialTab = tab,
                    weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                    lowEffects = false,
                    onLowEffects = {},
                    onOpenSettings = {},
                    onLaunchSettings = {},
                )
            },
            search = {},
            power = {},
        )
    }

    @Test
    fun openingQuickAccessFocusesThePanelAndBackClosesIt() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER)) }
        rule.waitForIdle()
        rule.onNodeWithText("Set your location in Settings").assertIsFocused()

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertNull(viewModel.state.value.overlay)
    }
}
