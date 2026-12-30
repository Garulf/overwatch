package com.garulf.overwatch.next.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.power.rememberTestSleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.COLOR_MODE_TITLE
import com.garulf.overwatch.settings.ui.FEATURED_ROW_TITLE
import com.garulf.overwatch.settings.ui.INTERFACE_STYLE_TITLE
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var display by mutableStateOf(DisplaySettings(interfaceStyle = InterfaceStyle.NEXT))
    private var menuOpens = 0

    @Before
    fun remote() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        compose.activity.useRemoteInput()
    }

    @Test
    fun rightEntersTheRowsAndBackReturnsToTheCategory() {
        showSettings(SettingsCategory.DISPLAY)
        category("Display").assertIsFocused()
        press(Key.DirectionRight)
        row(INTERFACE_STYLE_TITLE).assertIsFocused()
        back()
        category("Display").assertIsFocused()
        press(Key.DirectionLeft)
        category("Display").assertIsFocused()
        assertEquals(0, menuOpens)
        press(Key.DirectionDown)
        category("Appearance").assertIsFocused()
    }

    @Test
    fun allCategoriesFitAtLargeScaleAndDownSkipsTheGroupHeadings() {
        display = display.copy(autoUiScale = false, uiScale = 110)
        showSettings(SettingsCategory.SEARCH)
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val about = row("About").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("About ends at ${about.bottom}, screen ends at ${screen.bottom}", about.bottom <= screen.bottom)
        for (item in SettingsCategory.entries) {
            if (item != SettingsCategory.SEARCH) press(Key.DirectionDown)
            category(item.label).assertIsFocused().assertIsSelected()
        }
        row("Search settings").assertIsDisplayed()
    }

    @Test
    fun changingTheInterfaceKeepsFocusOnItsRow() {
        showSettings(SettingsCategory.DISPLAY)
        press(Key.DirectionRight)
        for (style in listOf(InterfaceStyle.BIG_PICTURE, InterfaceStyle.NEXT)) {
            press(Key.DirectionCenter)
            row(style.label).requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
            settle()
            assertEquals(style, display.interfaceStyle)
            row(INTERFACE_STYLE_TITLE).assertIsFocused()
        }
    }

    @Test
    fun colorModeBelongsToNextAlone() {
        showSettings(SettingsCategory.DISPLAY)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        row(COLOR_MODE_TITLE).assertIsFocused()
        press(Key.DirectionCenter)
        row(ColorMode.LIGHT.label).requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        assertEquals(ColorMode.LIGHT, display.colorMode)
        row(COLOR_MODE_TITLE).assertIsFocused()
        display = display.copy(interfaceStyle = InterfaceStyle.BIG_PICTURE)
        settle()
        row(COLOR_MODE_TITLE).assertDoesNotExist()
    }

    @Test
    fun featuredRowIsOptionalAndOnlyShownInNext() {
        showSettings(SettingsCategory.DISPLAY)
        row(FEATURED_ROW_TITLE).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(true, display.featuredRow)
        row(FEATURED_ROW_TITLE).assertIsFocused()
        display = display.copy(interfaceStyle = InterfaceStyle.BIG_PICTURE)
        settle()
        row(FEATURED_ROW_TITLE).assertDoesNotExist()
    }

    @Test
    fun theRemoteWorksTheScaleSlider() {
        display = display.copy(autoUiScale = false)
        showSettings(SettingsCategory.DISPLAY)
        val slider = compose.onNodeWithContentDescription("UI Scale")
        slider.requestFocus()
        press(Key.DirectionRight)
        slider.assertIsFocused()
        assertEquals(DisplaySettings.uiScales.first { it > 100 }, display.uiScale)
        press(Key.DirectionCenter)
        assertEquals(100, display.uiScale)
    }

    @Test
    fun powerTilesOpenBedtimeAndComeBackToIt() {
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(display) { PowerMenu(rememberTestSleepTimer(admin = true), OWNER_PROFILE) {} }
            }
        }
        settle()
        compose.onNodeWithText("Sleep").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Bedtime").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Sleep in 15 minutes").assertIsFocused()
        back()
        compose.onNodeWithText("Bedtime").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithText("30 min left").assertIsFocused()
    }

    private fun category(label: String) = compose.onNode(hasText(label) and hasClickAction() and isFocused())

    private fun row(title: String) = compose.onNode(hasText(title) and hasClickAction())

    private fun showSettings(category: SettingsCategory) {
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = { menuOpens++ },
            setUiScale = { display = display.copy(uiScale = it) },
            setInterfaceStyle = { display = display.copy(interfaceStyle = it) },
            setColorMode = { display = display.copy(colorMode = it) },
            setFeaturedRow = { display = display.copy(featuredRow = it) },
            profiles = ProfilesActions.Unavailable.copy(profiles = flowOf(listOf(OWNER_SEED))),
        )
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(display) {
                    SettingsScreen(
                        settings = LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = true, display = display),
                        hiddenApps = emptyList(),
                        imageLoader = ImageLoader.Builder(compose.activity).build(),
                        actions = actions,
                        initialCategory = category,
                    )
                }
            }
        }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
