package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import coil3.ImageLoader
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.ManualFrames
import com.garulf.overwatch.ui.sound.SoundSettings
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.sound.UiSounds
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SoundTogglesTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val uiSounds = mutableListOf<Boolean>()
    private val navigationSounds = mutableListOf<Boolean>()
    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()

    private fun render(uiOn: Boolean, navigationOn: Boolean = true) {
        leaveTouchMode()
        val sounds = UiSounds(player = { played += it }, settings = { SoundSettings(uiOn, navigationOn) }, afterFrames = frames::schedule)
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            setUiSounds = { uiSounds += it },
            setNavigationSounds = { navigationSounds += it },
        )
        val settings = LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false, uiSounds = uiOn, navigationSounds = navigationOn)
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalUiSounds provides sounds) {
                    SettingsScreen(
                        settings = settings,
                        hiddenApps = emptyList(),
                        imageLoader = ImageLoader.Builder(compose.activity).build(),
                        actions = actions,
                        initialCategory = SettingsCategory.APPEARANCE,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun row(title: String) = compose.onNode(hasText(title) and hasClickAction())

    @Test
    fun uiSoundsTogglesAndPlaysTheSwitchSound() {
        render(uiOn = true)
        row("UI sounds")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOn()
            .performClick()
        compose.waitForIdle()
        frames.pass()
        assertEquals(listOf(false), uiSounds)
        assertEquals(listOf(UiSound.TOGGLE_OFF), played)
    }

    @Test
    fun navigationSoundsTogglesWhileUiSoundsAreOn() {
        render(uiOn = true, navigationOn = false)
        row("Navigation sounds").requestFocus()
        row("Navigation sounds").assertIsFocused().assertIsOff()
        row("Navigation sounds").performClick()
        compose.waitForIdle()
        frames.pass()
        assertEquals(listOf(true), navigationSounds)
        assertEquals(listOf(UiSound.TOGGLE_ON), played)
    }

    @Test
    fun navigationSoundsCannotBeFocusedOrPressedWhileUiSoundsAreOff() {
        render(uiOn = false)
        row("UI sounds").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        row("Accent color").assertIsFocused()
        row("Navigation sounds").assertIsNotEnabled().assertIsOn().performClick()
        compose.waitForIdle()
        assertEquals(emptyList<Boolean>(), navigationSounds)
    }

    @Test
    fun turningUiSoundsOnIsSilentBecauseTheyWereOff() {
        render(uiOn = false)
        row("UI sounds").performClick()
        compose.waitForIdle()
        frames.pass()
        assertEquals(listOf(true), uiSounds)
        assertEquals(emptyList<UiSound>(), played)
    }
}
