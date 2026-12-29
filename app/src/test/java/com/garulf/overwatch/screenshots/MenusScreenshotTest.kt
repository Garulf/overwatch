package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Text
import com.garulf.overwatch.ha.HaClient
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.ConnectedAccessory
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.power.rememberTestSleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.quick.QuickSystemState
import com.garulf.overwatch.quick.SystemLink
import com.garulf.overwatch.quick.VolumeLevel
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.HourWeather
import com.garulf.overwatch.weather.WeatherState
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"
private val NOW = Instant.parse("2026-12-11T14:00:00Z").toEpochMilli()

/** Renders the side menu, Quick Access, power menu and a toast over a stand-in page at 1920x1080; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MenusScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))

    @Test
    fun sideMenu() {
        render()
        dispatch(ShellEvent.Choose(MenuItem.GAMES))
        dispatch(ShellEvent.OpenMenu)
        press(Key.DirectionDown)
        capture("menus-side-menu")
    }

    @Test
    fun quickSettings() {
        render()
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        capture("menus-quick-settings")
    }

    @Test
    fun quickWeather() {
        render()
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER))
        capture("menus-quick-weather")
    }

    @Test
    fun quickHomeAssistant() {
        render(homeAssistant())
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.HOME_ASSISTANT))
        capture("menus-quick-home-assistant")
    }

    @Test
    fun nextQuickSettings() {
        render(homeAssistant(), InterfaceStyle.NEXT)
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        modes.capture("next-quick-settings")
    }

    @Test
    fun nextQuickWeather() {
        render(style = InterfaceStyle.NEXT)
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER))
        modes.capture("next-quick-weather")
    }

    @Test
    fun nextQuickHomeAssistant() {
        render(homeAssistant(), InterfaceStyle.NEXT)
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.HOME_ASSISTANT))
        modes.capture("next-quick-home-assistant")
    }

    @Test
    fun powerMenu() {
        render()
        dispatch(ShellEvent.OpenMenu)
        dispatch(ShellEvent.Choose(MenuItem.POWER))
        capture("menus-power")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        capture("menus-bedtime")
    }

    @Test
    fun toast() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize()) {
                    StandInPage()
                    MessageBar(
                        "Switched to Test Person. YouTube and Plex keep their sign-ins, and every shelf on Home is rebuilt for this profile, from Continue Watching to the last shelf.",
                        Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        }
        settle()
        capture("menus-toast")
    }

    private fun homeAssistant(): HaSession {
        val devices = listOf(
            HaEntity("light.floor", "Floor lamp", "Lounge", HaKind.LIGHT, on = true, level = 65),
            HaEntity("fan.ceiling", "Ceiling fan", "Bedroom", HaKind.FAN),
            HaEntity("scene.movie", "Movie night", "Lounge", HaKind.SCENE),
        )
        val client = object : HaClient {
            override val address = "https://ha.example"
            override suspend fun load() = devices
            override suspend fun execute(entity: HaEntity, level: Int?) = Unit
        }
        return HaSession(client, compose.activity.lifecycleScope, devices.map { it.id }, devices)
    }

    private fun render(session: HaSession? = null, style: InterfaceStyle = InterfaceStyle.BIG_PICTURE) {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings(interfaceStyle = style)) {
                    if (style == InterfaceStyle.NEXT) modes.Page { Shell(session) } else Shell(session)
                }
            }
        }
        settle()
    }

    @Composable
    private fun Shell(session: HaSession?) {
        ShellScreen(
            viewModel = shell,
            home = { StandInPage() },
            apps = {},
            settings = {},
            games = { StandInPage() },
            quickAccess = { tab ->
                QuickAccessPanel(
                    initialTab = tab,
                    homeAssistant = session,
                    weather = seattle,
                    lowEffects = false,
                    onLowEffects = {},
                    onOpenSettings = {},
                    onLaunchSettings = {},
                    now = { NOW },
                    system = QuickSystemState(
                        volume = VolumeLevel(9, 15),
                        remote = RemoteStatus(connected = true, batteryPercent = 74),
                        network = NetworkKind.WIFI,
                        devices = flowOf(listOf(
                            ConnectedAccessory("Onn-Remote", AccessoryKind.REMOTE, 74, active = true),
                            ConnectedAccessory("Wireless Controller", AccessoryKind.CONTROLLER, 13),
                            ConnectedAccessory("Studio Headphones", AccessoryKind.HEADPHONES),
                        )),
                        availableLinks = setOf(SystemLink.SOUND, SystemLink.NETWORK, SystemLink.ALL_SETTINGS),
                    ),
                )
            },
            search = {},
            power = { PowerMenu(rememberTestSleepTimer(admin = true), OWNER_PROFILE) {} },
        )
    }

    private val modes = BothModes(::settle, ::capture)

    private fun dispatch(event: ShellEvent) {
        compose.runOnIdle { shell.dispatch(event) }
        settle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun capture(name: String) {
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}

@Composable
private fun StandInPage() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF3B6E9C), Color(0xFF1B2838), Color(0xFF9C6A3B)))),
    ) {
        Text(
            "Page content",
            color = Color.White,
            fontSize = 32.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp),
        )
    }
}

private val forecast = Forecast(
    fetchedAt = NOW - 12 * 60_000L,
    latitude = 47.6,
    longitude = -122.3,
    unit = TemperatureUnit.CELSIUS,
    utcOffsetSeconds = 0,
    current = CurrentWeather(temperature = 7.4, code = 2, isDay = true),
    hourly = (14..23).map { hour ->
        HourWeather("2026-12-11T%02d:00".format(hour), 7.0 - (hour - 14) * 0.6, if (hour < 18) 2 else 61, hour < 17, 20)
    },
    daily = listOf(0, 3, 61, 71, 2, 0, 3).mapIndexed { index, code ->
        DayWeather("2026-12-%02d".format(11 + index), code, max = 9.0 - index, min = 2.0 - index / 2.0)
    },
)

private val seattle = WeatherState(
    location = GeoLocation("Seattle", "Washington", "US", 47.6, -122.3),
    forecast = forecast,
    unit = TemperatureUnit.CELSIUS,
)
