package com.garulf.overwatch.quick

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.BackdropArtLoader
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.Overlay
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class QuickAccessFocusTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val viewModel = ShellViewModel(flowOf(false))
    private val noLocation = WeatherState(null, null, TemperatureUnit.CELSIUS)

    @Composable
    private fun Panel(tab: QuickTab) = QuickAccessPanel(
        initialTab = tab,
        weather = noLocation,
        lowEffects = false,
        onLowEffects = {},
        onOpenSettings = {},
        onLaunchSettings = {},
    )

    private fun setShell(home: @Composable (Boolean) -> Unit = {}) = rule.setContent {
        BackHandler { viewModel.dispatch(ShellEvent.Back) }
        ShellScreen(
            viewModel = viewModel,
            home = home,
            apps = {},
            settings = {},
            quickAccess = { tab -> Panel(tab) },
            search = {},
            power = {},
        )
    }

    private fun setShellWithHome() {
        val context = rule.activity
        val imageLoader = ImageLoader.Builder(context).build()
        val homeViewModel = HomeViewModel(
            apps = MutableStateFlow(listOf(app("Alpha"), app("Bravo"))),
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            weather = MutableStateFlow(noLocation),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
        )
        setShell { overlayOpen ->
            HomeScreen(
                viewModel = homeViewModel,
                network = MutableStateFlow(NetworkKind.WIFI),
                imageLoader = imageLoader,
                backdropLoader = BackdropArtLoader(context, imageLoader),
                overlayOpen = overlayOpen,
                onShellEvent = viewModel::dispatch,
                profile = null,
                onOpenProfiles = {},
            )
        }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun app(name: String) = LaunchableApp("com.example.$name", "$name.Main", name, isLeanback = true)

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun pressBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun openingQuickAccessFocusesThePanelAndBackClosesIt() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER)) }
        rule.waitForIdle()
        rule.onNodeWithText("Set your location in Settings").assertIsFocused()

        pressBack()
        assertNull(viewModel.state.value.overlay)
    }

    @Test
    fun backFromQuickAccessReturnsFocusToTheBell() {
        openFromTopBarAndClose(rightPresses = 1)
        rule.onNodeWithContentDescription("Notifications").assertIsFocused()
    }

    @Test
    fun backFromQuickAccessReturnsFocusToTheWeatherItem() {
        openFromTopBarAndClose(rightPresses = 2)
        rule.onNodeWithText("Set location").assertIsFocused()
    }

    private fun openFromTopBarAndClose(rightPresses: Int) {
        setShellWithHome()
        press(Key.DirectionUp)
        rule.onNodeWithContentDescription("Search").assertIsFocused()
        repeat(rightPresses) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertTrue(viewModel.state.value.overlay is Overlay.QuickAccess)

        pressBack()
        assertNull(viewModel.state.value.overlay)
        rule.waitForIdle()
    }
}
