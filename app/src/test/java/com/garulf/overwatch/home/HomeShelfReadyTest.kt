package com.garulf.overwatch.home

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.AppDiscoveryIssue
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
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

@OptIn(ExperimentalTestApi::class)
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

    @Test
    fun scanFailureOffersRetryAndSettingsThenFocusesTheRecoveredShelf() {
        val apps = MutableStateFlow<List<LaunchableApp>?>(null)
        val issue = MutableStateFlow<AppDiscoveryIssue?>(null)
        var refreshes = 0
        val events = mutableListOf<ShellEvent>()
        var ready = 0
        render(apps, issue, { refreshes++ }, { events += it }) { ready++ }
        val initialRefreshes = refreshes
        compose.onNodeWithText("Retry").assertDoesNotExist()
        issue.value = AppDiscoveryIssue.DELAYED
        settle()
        compose.onNodeWithText("Retry").assertIsFocused()
        press(Key.DirectionRight)
        issue.value = AppDiscoveryIssue.FAILED
        settle()
        compose.onNodeWithText("Settings").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(ShellEvent.Choose(MenuItem.SETTINGS)), events)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(initialRefreshes + 1, refreshes)
        assertEquals(1, ready)

        apps.value = listOf(crossy)
        issue.value = null
        settle()
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.onAllNodes(hasClickAction())[0].assertIsFocused()
        assertEquals(1, ready)
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun render(
        apps: MutableStateFlow<List<LaunchableApp>?>,
        issue: MutableStateFlow<AppDiscoveryIssue?> = MutableStateFlow(null),
        refreshApps: () -> Unit = {},
        onShellEvent: (ShellEvent) -> Unit = {},
        onShelfReady: () -> Unit,
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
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
            appDiscoveryIssue = issue,
            refreshApps = refreshApps,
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
                    onShellEvent = onShellEvent,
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
