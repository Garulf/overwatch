package com.garulf.overwatch.shell

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.power.rememberTestSleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MenusFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            ShellScreen(
                viewModel = shell,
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
                power = { PowerMenu(rememberTestSleepTimer(), OWNER_PROFILE) {} },
            )
        }
    }

    private fun dispatch(event: ShellEvent) {
        compose.runOnIdle { shell.dispatch(event) }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun sideMenuFocusesTheCurrentPage() {
        dispatch(ShellEvent.Choose(MenuItem.MOVIES))
        dispatch(ShellEvent.OpenMenu)
        compose.onNodeWithText("Movies").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("TV Shows").assertIsFocused()
    }

    @Test
    fun quickSettingsFocusesTheFirstRow() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        compose.onNodeWithText("Sound output").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Launcher sounds").assertIsFocused()
    }

    @Test
    fun weatherWithoutALocationFocusesTheSettingsRow() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER))
        compose.onNodeWithText("Set your location in Settings").assertIsFocused()
    }

    @Test
    fun emptyNotificationsFocusTheirTab() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS))
        compose.onNodeWithContentDescription("Notifications").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
        compose.onNodeWithText("Sound output").assertExists()
    }

    @Test
    fun powerMenuFocusesSleepThenBedtimeThenCancel() {
        dispatch(ShellEvent.OpenMenu)
        dispatch(ShellEvent.Choose(MenuItem.POWER))
        compose.onNodeWithText("Sleep").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Bedtime").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Cancel").assertIsFocused()
    }

    @Test
    fun leftFromAQuickSettingsRowReachesItsTab() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
    }

    @Test
    fun leftOnTheRailStaysOnTheTab() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
    }

    @Test
    fun rightOnTheRailReturnsToTheRows() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        compose.onNodeWithText("Sound output").assertIsFocused()
    }

    @Test
    fun powerMenuIgnoresUpAtTheTopAndRightOnSleep() {
        dispatch(ShellEvent.OpenMenu)
        dispatch(ShellEvent.Choose(MenuItem.POWER))
        press(Key.DirectionUp)
        compose.onNodeWithText("Sleep").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Sleep").assertIsFocused()
    }

    @Test
    fun backClosesEachMenu() {
        listOf(
            ShellEvent.OpenMenu,
            ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS),
            ShellEvent.Choose(MenuItem.POWER),
        ).forEach { open ->
            dispatch(open)
            assertNotNull(shell.state.value.overlay)
            dispatch(ShellEvent.Back)
            assertNull(shell.state.value.overlay)
        }
    }
}
