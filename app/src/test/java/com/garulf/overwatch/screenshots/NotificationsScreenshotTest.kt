package com.garulf.overwatch.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.ToastBar
import com.garulf.overwatch.home.ToastContent
import com.garulf.overwatch.home.TopBar
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"
private val NOW = Instant.parse("2026-12-11T14:00:00Z").toEpochMilli()
private const val MINUTE = 60_000L

/** Renders the notification rows, the bell badge, a notice toast and the Notifications pane from made-up notices; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NotificationsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun notificationRows() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize()) {
                    StandInPage()
                    QuickAccessPanel(
                        initialTab = QuickTab.NOTIFICATIONS,
                        weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                        lowEffects = false,
                        onLowEffects = {},
                        onOpenSettings = {},
                        onLaunchSettings = {},
                        now = { NOW },
                        notices = madeUpNotices,
                    )
                }
            }
        }
        settle()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        capture("notifications-rows")
    }

    @Test
    fun bellBadge() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize()) {
                    StandInPage()
                    TopBar(
                        weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                        network = NetworkKind.WIFI,
                        now = Instant.ofEpochMilli(NOW),
                        searchFocus = FocusRequester(),
                        notificationsFocus = FocusRequester(),
                        weatherFocus = FocusRequester(),
                        downFocus = FocusRequester(),
                        onOpenMenu = {},
                        onSearch = {},
                        onNotifications = {},
                        onWeather = {},
                        profile = null,
                        onProfiles = {},
                        badgeCount = 3,
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    )
                }
            }
        }
        settle()
        capture("notifications-bell-badge")
    }

    @Test
    fun noticeToast() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize()) {
                    StandInPage()
                    ToastBar(
                        ToastContent(
                            body = "Are we still on for the board game night on Friday? I can bring snacks.",
                            title = "Sam Example",
                            icon = madeUpIcon(),
                        ),
                        Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        }
        settle()
        capture("notifications-toast")
    }

    @Test
    fun nextNotices() {
        leaveTouchMode()
        var content by mutableStateOf<ToastContent?>(
            ToastContent(
                body = "Are we still on for the board game night on Friday? I can bring snacks.",
                title = "Sam Example",
                icon = madeUpIcon(),
                family = NoticeFamily.SYSTEM,
            ),
        )
        val modes = BothModes(::settle, ::capture)
        showNext(modes) {
            NextClock(Instant.ofEpochMilli(NOW), Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 60.dp))
            ToastBar(content, Modifier.align(Alignment.BottomEnd))
        }
        modes.capture("next-notice")
        content = ToastContent(body = "Overwatch 1.2.3", title = "Update available", family = NoticeFamily.UPDATES)
        settle()
        modes.capture("next-notice-update")
        content = ToastContent(body = "Can't reach the PC. Check that it is awake and on the network.")
        settle()
        modes.capture("next-notice-message")
    }

    @Test
    fun nextNotificationRows() {
        leaveTouchMode()
        val modes = BothModes(::settle, ::capture)
        showNext(modes) {
            QuickAccessPanel(
                initialTab = QuickTab.NOTIFICATIONS,
                weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                lowEffects = false,
                onLowEffects = {},
                onOpenSettings = {},
                onLaunchSettings = {},
                now = { NOW },
                notices = madeUpNotices,
            )
        }
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        modes.capture("next-notifications-rows")
    }

    private fun showNext(modes: BothModes, content: @Composable BoxScope.() -> Unit) {
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings(interfaceStyle = InterfaceStyle.NEXT)) {
                    modes.Page {
                        Box(Modifier.fillMaxSize().background(LocalNextTokens.current.room)) { content() }
                    }
                }
            }
        }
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
    )
}

private fun madeUpIcon(): ImageBitmap {
    val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.rgb(0x2E, 0x8B, 0x57))
    val paint = Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true }
    canvas.drawCircle(48f, 48f, 26f, paint)
    return bitmap.asImageBitmap()
}

private val madeUpNotices = listOf(
    Notice(
        key = "system:example.chat:1",
        family = NoticeFamily.SYSTEM,
        title = "Sam Example",
        body = "Are we still on for the board game night on Friday? I can bring snacks.",
        packageName = "com.example.chat",
        postedAt = NOW - 2 * MINUTE,
        firstSeenAt = null,
        target = NoticeTarget.SystemIntent("system:example.chat:1"),
    ),
    Notice(
        key = "game_host:host-1",
        family = NoticeFamily.GAME_HOST,
        title = "Living Room PC is online",
        body = "Ready to stream.",
        packageName = null,
        postedAt = NOW - 45 * MINUTE,
        firstSeenAt = NOW - 30 * MINUTE,
        target = NoticeTarget.Games,
    ),
    Notice(
        key = "apps:com.example.player",
        family = NoticeFamily.APPS,
        title = "App updated",
        body = "Example Player",
        packageName = "com.example.player",
        postedAt = NOW - 26 * 60 * MINUTE,
        firstSeenAt = NOW - 25 * 60 * MINUTE,
        target = NoticeTarget.OpenApp("com.example.player"),
    ),
)
