package com.garulf.overwatch.home

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasNoClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.apps.AppDiscoveryIssue
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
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

    private val window = object : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
    }
    private var overlayOpen by mutableStateOf(false)
    private var focusReports = 0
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
    fun shelfDataAloneCannotReportActionableFocus() {
        window.isWindowFocused = false
        var ready = 0
        render(MutableStateFlow(listOf(crossy, netflix))) { ready++ }
        assertEquals(1, ready)
        assertEquals(0, focusReports)
        overlayOpen = true
        window.isWindowFocused = true
        settle()
        assertEquals(0, focusReports)
        overlayOpen = false
        settle()
        compose.onNodeWithTag("home_shelf_0").assertHasClickAction().assertIsFocused()
        assertEquals(1, focusReports)
        press(Key.DirectionRight)
        compose.onNodeWithTag("home_shelf_1").assertHasClickAction().assertIsFocused()
    }

    @Test
    fun refreshingTheAppListKeepsTheSelectedPackageFocusedAfterItMoves() {
        val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(crossy, netflix))
        render(apps) {}
        press(Key.DirectionRight)
        compose.onNodeWithTag("home_shelf_1").assertIsFocused().assertTextContains(netflix.label)

        val updated = netflix.copy(label = "Netflix TV", lastUpdateTime = 1)
        val added = LaunchableApp("pkg.music", "music.Main", "Music", isLeanback = true)
        apps.value = listOf(crossy, added, updated)
        settle()
        compose.onNodeWithTag("home_shelf_2").assertIsFocused().assertTextContains(updated.label)
        compose.onNode(hasText(updated.label) and hasNoClickAction()).assertExists()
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
        assertEquals(0, focusReports)

        apps.value = listOf(crossy)
        issue.value = null
        settle()
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.onNodeWithTag("home_shelf_0").assertIsFocused()
        assertEquals(1, focusReports)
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
            appPrefs = flowOf(
                listOf(crossy.packageName, "pkg.music", netflix.packageName).mapIndexed { order, name ->
                    AppPref("owner", name, pinned = true, hidden = false, pinOrder = order)
                },
            ),
            weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
            appDiscoveryIssue = issue,
            refreshApps = refreshApps,
            computeDispatcher = Dispatchers.Unconfined,
        )
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) {
                OverwatchTheme {
                    HomeScreen(
                        viewModel = viewModel,
                        network = MutableStateFlow(NetworkKind.WIFI),
                        imageLoader = imageLoader,
                        backdropLoader = BackdropArtLoader(context, imageLoader, worker = Dispatchers.Unconfined),
                        overlayOpen = overlayOpen,
                        onShellEvent = onShellEvent,
                        profile = null,
                        onOpenProfiles = {},
                        onShelfReady = onShelfReady,
                        onShelfFocused = { focusReports++ },
                    )
                }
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
