package com.garulf.overwatch.shell

import android.app.Application
import android.view.View
import android.view.ViewConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.power.rememberTestSleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.footerGlyphTag
import com.garulf.overwatch.ui.pageMenuEdge
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MenusFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))
    private var pageBacks = 0
    private val nights = mutableListOf<MenuItem>()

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
                page = {
                    BackHandler { pageBacks++ }
                    Column {
                        Box(Modifier.size(40.dp).testTag("play").pageMenuEdge().focusable())
                        Box(Modifier.size(40.dp).testTag("first-card").pageMenuEdge().focusable())
                    }
                },
                power = { PowerMenu(rememberTestSleepTimer(), OWNER_PROFILE) {} },
                nightDialog = { item, _ -> LaunchedEffect(item) { nights += item } },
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
    fun holdingOkOpensTheAdvertisedActionAndDoesNotAlsoChooseThePage() {
        dispatch(ShellEvent.OpenMenu)
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertDoesNotExist()
        press(Key.DirectionDown)
        compose.onNodeWithText("GAME NIGHT").assertExists()
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithText("MOVIE NIGHT").assertExists()
        compose.onNodeWithText("GAME NIGHT").assertDoesNotExist()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf(MenuItem.MOVIES), nights)
        assertEquals(ShellState(overlay = Overlay.Menu), shell.state.value)
    }

    @Test
    fun pressingOkStillOpensGamesNormallyAndMovieNightHasAnExitHint() {
        dispatch(ShellEvent.StartMovieNight)
        dispatch(ShellEvent.OpenMenu)
        compose.onNodeWithText("END MOVIE NIGHT").assertExists()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(ShellState(Section.GAMES), shell.state.value)
        assertEquals(emptyList<MenuItem>(), nights)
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
    fun backAndRightCloseTheMenuBeforeThePageAndRestoreTheOpeningRow() {
        dispatch(ShellEvent.Choose(MenuItem.MOVIES))
        dispatch(ShellEvent.OpenPage(Page.Details("movie")))
        compose.onNodeWithTag("play").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("first-card").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Movies").assertIsFocused()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("first-card").assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        compose.onNodeWithTag("first-card").assertIsFocused()
        assertEquals(0, pageBacks)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, pageBacks)
    }

    @Test
    fun okOnTheQuickAccessRailEntersTheSelectedPanel() {
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS))
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Sound output").assertIsFocused()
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
