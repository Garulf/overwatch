package com.garulf.overwatch.settings.ui

import android.app.Application
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.sync.lan.LanPairing
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.sync.lan.LanState
import com.garulf.overwatch.ui.LauncherDisplay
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

    private val display = mutableStateOf(DisplaySettings())
    private val units = mutableListOf<TemperatureUnit>()
    private val profiles = MutableStateFlow(listOf(OWNER_SEED))
    private val accents = mutableListOf<Pair<ProfileId, AccentColor>>()
    private val homeKeyConnected = MutableStateFlow(false)
    private val launchedSettings = mutableListOf<String?>()

    private fun render(category: SettingsCategory, unit: TemperatureUnit = TemperatureUnit.CELSIUS, inShell: Boolean = false) {
        leaveTouchMode()
        val actions = SettingsActions(
            setUnit = { units += it }, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = { launchedSettings += it.action }, openMenu = {},
            homeKeyConnected = homeKeyConnected,
            setAutoUiScale = { display.value = display.value.copy(autoUiScale = it) },
            setAutoScreenSize = { display.value = display.value.copy(autoScreenSize = it) },
            setUiScale = { display.value = display.value.copy(uiScale = it) },
            setScreenSize = { display.value = display.value.copy(screenSize = it) },
            profiles = ProfilesActions.Unavailable.copy(
                profiles = profiles,
                setAccent = { id, color -> accents += id to color },
            ),
        )
        val settings = @Composable {
            SettingsScreen(
                settings = LauncherSettings(null, unit, lowEffects = false, display = display.value),
                hiddenApps = emptyList(),
                imageLoader = ImageLoader.Builder(compose.activity).build(),
                actions = actions,
                initialCategory = category,
            )
        }
        val shell = ShellViewModel(flowOf(false)).apply { dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) }
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(display.value) {
                    if (inShell) {
                        ShellScreen(
                            viewModel = shell, home = {}, apps = {}, settings = { settings() }, quickAccess = {}, search = {}, power = {},
                        )
                    } else {
                        settings()
                    }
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
    fun ownerPinHandsFocusToPairingAndTheRemoteCanSelectANearbyTv() {
        leaveTouchMode()
        val unlocked = mutableStateOf(false)
        val other = LanPeer("other", "Living room")
        val lan = mutableStateOf(LanState())
        compose.setContent {
            OverwatchTheme {
                Column {
                    SettingRow("Paired TVs") {}
                    if (!unlocked.value) {
                        OwnerGatePane("Owner", { if (it == "2222") PinCheck.Ok else PinCheck.Wrong }) {
                            unlocked.value = true
                        }
                    } else {
                        TvPairingControls(
                            lan.value, focusOnOpen = unlocked.value,
                            open = { lan.value = LanState(pairingOpen = true, nearby = listOf(other)) },
                            close = { lan.value = LanState() },
                            pair = { id ->
                                assertEquals(other.id, id)
                                lan.value = lan.value.copy(pairing = LanPairing(other, null, false))
                            },
                            confirm = {},
                            reject = { lan.value = lan.value.copy(pairing = null) },
                        )
                    }
                }
            }
        }
        fun press(key: Key) {
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        repeat(4) { press(Key.DirectionCenter) }
        compose.onNodeWithText("Wrong PIN.").assertExists()
        compose.onNodeWithTag("pin:1").assertIsFocused()
        press(Key.DirectionRight)
        repeat(4) { press(Key.DirectionCenter) }
        compose.onNodeWithText("Pair another TV").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Stop looking for TVs").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText(other.name).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Cancel").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Stop looking for TVs").assertIsFocused()
    }

    @Test
    fun remoteAdjustsEachSliderWithoutLosingFocusOrClippingTheFooter() {
        render(SettingsCategory.DISPLAY, inShell = true)
        fun footer() = compose.onNodeWithTag(FOOTER_TAG).fetchSemanticsNode().boundsInRoot
        fun press(key: Key) {
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        val original = footer()
        val ui = compose.onNodeWithContentDescription("UI Scale")
        val image = compose.onNodeWithContentDescription("Image Scale")
        ui.assertDoesNotExist()
        image.assertDoesNotExist()
        compose.onNodeWithText("Automatically Scale User Interface").requestFocus()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        ui.assertIsFocused()
        repeat(3) { press(Key.DirectionRight) }
        ui.assertIsFocused()
        assertEquals(110, display.value.uiScale)
        assertEquals(original.height * 1.1f, footer().height, 1f)
        assertEquals(original.width, footer().width, 1f)
        press(Key.DirectionDown)
        compose.onNodeWithText("Automatically Scale Image").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionLeft) }
        image.assertIsFocused()
        assertEquals(90, display.value.screenSize)
        val inset = footer()
        assertEquals(original.width * 0.9f, inset.width, 1f)
        assertEquals(original.width * 0.05f, inset.left, 1f)
        assertEquals(original.bottom * 0.95f, inset.bottom, 1f)
        press(Key.DirectionCenter)
        assertEquals(100, display.value.screenSize)
        image.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        ui.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        ui.assertDoesNotExist()
        assertEquals(original, footer())
        press(Key.DirectionCenter)
        assertEquals(110, display.value.uiScale)
        assertEquals(original.height * 1.1f, footer().height, 1f)
    }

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
    fun holdHomeOpensAndroidAccessibilityAndTracksTheServiceConnection() {
        render(SettingsCategory.DEVICE)
        val row = hasText("Hold Home for quick settings")
        compose.onNode(row and hasText("Inactive") and hasText("Overwatch Home button", substring = true)).performClick()
        assertEquals(listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS), launchedSettings)
        homeKeyConnected.value = true
        compose.onNode(row and hasText("Active")).assertExists()
        homeKeyConnected.value = false
        compose.onNode(row and hasText("Inactive")).assertExists()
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
