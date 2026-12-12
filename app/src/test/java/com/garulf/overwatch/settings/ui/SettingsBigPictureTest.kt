package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import coil3.ImageLoader
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsBigPictureTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val units = mutableListOf<TemperatureUnit>()
    private val profiles = MutableStateFlow(listOf(OWNER_SEED))
    private val accents = mutableListOf<Pair<ProfileId, AccentColor>>()

    private fun render(category: SettingsCategory, unit: TemperatureUnit = TemperatureUnit.CELSIUS) {
        leaveTouchMode()
        val actions = SettingsActions(
            setUnit = { units += it }, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            profiles = ProfilesActions.Unavailable.copy(
                profiles = profiles,
                setAccent = { id, color -> accents += id to color },
            ),
        )
        compose.setContent {
            OverwatchTheme {
                SettingsScreen(
                    settings = LauncherSettings(null, unit, lowEffects = false),
                    hiddenApps = emptyList(),
                    imageLoader = ImageLoader.Builder(compose.activity).build(),
                    actions = actions,
                    initialCategory = category,
                )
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
}
