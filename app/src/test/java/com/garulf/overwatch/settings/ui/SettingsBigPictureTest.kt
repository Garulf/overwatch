package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import coil3.ImageLoader
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MAX_ROW_MOVES = 40

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsBigPictureTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val units = mutableListOf<TemperatureUnit>()
    private val profiles = MutableStateFlow(listOf(OWNER_SEED))
    private val accents = mutableListOf<Pair<ProfileId, AccentColor>>()

    private fun render(category: SettingsCategory, unit: TemperatureUnit = TemperatureUnit.CELSIUS, inShell: Boolean = false) {
        leaveTouchMode()
        val actions = SettingsActions(
            setUnit = { units += it }, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            profiles = ProfilesActions.Unavailable.copy(
                profiles = profiles,
                setAccent = { id, color -> accents += id to color },
            ),
        )
        val settings = @Composable {
            SettingsScreen(
                settings = LauncherSettings(null, unit, lowEffects = false),
                hiddenApps = emptyList(),
                imageLoader = ImageLoader.Builder(compose.activity).build(),
                actions = actions,
                initialCategory = category,
            )
        }
        val shell = ShellViewModel(flowOf(false)).apply { dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) }
        compose.setContent {
            OverwatchTheme {
                if (inShell) {
                    ShellScreen(
                        viewModel = shell, home = {}, apps = {}, settings = { settings() }, quickAccess = {}, search = {}, power = {},
                    )
                } else {
                    settings()
                }
            }
        }
        compose.waitForIdle()
    }

    /** A remote never puts the TV in touch mode, and Compose only focuses clickables outside it. */
    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test
    fun temperatureUnitOpensAListPickerAndAppliesThePick() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        assertTrue(units.isEmpty())
        compose.onNodeWithText("Fahrenheit").performClick()
        compose.waitForIdle()
        assertEquals(listOf(TemperatureUnit.FAHRENHEIT), units)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun thePickerFocusesTheCurrentValue() {
        render(SettingsCategory.INTEGRATIONS, unit = TemperatureUnit.FAHRENHEIT)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Fahrenheit") and isFocused()).assertExists()
    }

    @Test
    fun backingOutOfThePickerChangesNothing() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertTrue(units.isEmpty())
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun pickingTheCurrentValueDoesNotApplyIt() {
        render(SettingsCategory.INTEGRATIONS, unit = TemperatureUnit.FAHRENHEIT)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Fahrenheit") and isFocused()).performClick()
        compose.waitForIdle()
        assertTrue(units.isEmpty())
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun focusReturnsToTheValueRowAfterAPick() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fahrenheit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Temperature unit") and isFocused()).assertExists()
    }

    @Test
    fun focusReturnsToTheValueRowAfterCancel() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Temperature unit") and isFocused()).assertExists()
    }

    @Test
    fun accentColorOpensAListPickerAndAppliesThePick() {
        render(SettingsCategory.APPEARANCE)
        compose.onNodeWithText("Accent color").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(AccentColor.PURPLE.label).performClick()
        compose.waitForIdle()
        assertEquals(listOf(OWNER_SEED.id to AccentColor.PURPLE), accents)
    }

    @Test
    fun categoryHeadingAndProfileLineAreShown() {
        render(SettingsCategory.DEVICE)
        compose.onNode(hasText("Device") and isHeading).assertExists()
        compose.onNodeWithText("Owner · owner, all settings unlocked").assertExists()
    }

    @Test
    fun confirmIsFocusedFirst() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme { ConfirmDialog("Remove channel?", "Test Channel is taken off the channel list for this profile.", "Remove", {}, {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Remove channel?").assertExists()
        compose.onNodeWithText("Remove").assertIsFocused()
    }

    @Test
    fun aLoneCloseButtonIsFocused() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme { ImportConfirmDialog(com.garulf.overwatch.backup.DecodeResult.Invalid("bad"), {}, {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithText(INVALID_MESSAGE).assertExists()
        compose.onNodeWithText("Close").assertIsFocused()
    }

    @Test
    fun movingDownTheRowsKeepsTheFocusedRowAboveTheFooter() {
        render(SettingsCategory.INTEGRATIONS, inShell = true)
        compose.onNodeWithText("Temperature unit").requestFocus()
        compose.waitForIdle()
        var moves = 0
        while (moves < MAX_ROW_MOVES) {
            moves++
            val before = compose.onNode(isFocused()).fetchSemanticsNode().id
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
            val focused = compose.onNode(isFocused())
            if (focused.fetchSemanticsNode().id == before) break
            val footerTop = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot().top
            val bottom = focused.getBoundsInRoot().bottom
            assertTrue("focused row ends at $bottom, the footer starts at $footerTop", bottom <= footerTop)
        }
        assertTrue("walked past at least a screen of rows", moves > 3)
    }
}
