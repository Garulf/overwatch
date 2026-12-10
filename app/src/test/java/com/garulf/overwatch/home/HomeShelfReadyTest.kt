package com.garulf.overwatch.home

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeShelfReadyTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val crossy = LaunchableApp("pkg.crossy", "crossy.Main", "Crossy Road", isLeanback = true)
    private val netflix = LaunchableApp("pkg.netflix", "netflix.Main", "Netflix", isLeanback = true)

    @Test
    fun readyCalledOnceWhenShelfArrives() {
        val apps = MutableStateFlow<List<LaunchableApp>?>(null)
        var ready = 0
        render(apps) { ready++ }
        assertEquals(0, ready)

        apps.value = listOf(crossy)
        settle()
        assertEquals(1, ready)

        apps.value = listOf(crossy, netflix)
        settle()
        assertEquals(1, ready)
    }

    private fun render(apps: MutableStateFlow<List<LaunchableApp>?>, onShelfReady: () -> Unit) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val imageLoader = ImageLoader.Builder(context).build()
        val viewModel = HomeViewModel(
            apps = apps,
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
            computeDispatcher = Dispatchers.Unconfined,
        )
        compose.setContent {
            OverwatchTheme {
                HomeScreen(
                    viewModel = viewModel,
                    network = MutableStateFlow(NetworkKind.WIFI),
                    imageLoader = imageLoader,
                    backdropLoader = BackdropArtLoader(context, imageLoader, worker = Dispatchers.Unconfined),
                    overlayOpen = false,
                    onShellEvent = {},
                    profile = null,
                    onOpenProfiles = {},
                    onShelfReady = onShelfReady,
                )
            }
        }
        settle()
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }
}
