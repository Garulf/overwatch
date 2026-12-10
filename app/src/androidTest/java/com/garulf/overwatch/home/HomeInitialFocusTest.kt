package com.garulf.overwatch.home

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class HomeInitialFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private fun app(name: String) = LaunchableApp("com.example.$name", "$name.Main", name, isLeanback = true)

    @Test
    fun firstCapsuleIsFocusedOnceTheShelfLoads() {
        val apps = MutableStateFlow<List<LaunchableApp>?>(null)
        val viewModel = HomeViewModel(
            apps = apps,
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val imageLoader = ImageLoader.Builder(context).build()
        rule.setContent {
            HomeScreen(
                viewModel = viewModel,
                network = MutableStateFlow(NetworkKind.WIFI),
                imageLoader = imageLoader,
                backdropLoader = BackdropArtLoader(context, imageLoader),
                overlayOpen = false,
                onShellEvent = {},
                profile = null,
                onOpenProfiles = {},
            )
        }
        rule.waitForIdle()
        apps.value = listOf(app("Alpha"), app("Bravo"))
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isFocused()).assertTextContains("Alpha", substring = true)
    }
}
