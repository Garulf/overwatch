package com.garulf.overwatch.ui.sound

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.home.EmptyCapsule
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SoundKeysFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()
    private var settings = SoundSettings()
    private val sounds = UiSounds(player = { played += it }, settings = { settings }, afterFrames = frames::schedule)
    private var clicks = 0

    private fun capsules() {
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalUiSounds provides sounds) {
                    Box(Modifier.fillMaxSize().uiSoundKeys()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (0 until 3).forEach { index ->
                                EmptyCapsule(
                                    style = CapsuleStyle(120.dp, 160.dp, hero = false, focused = false, tint = Color.Gray),
                                    onClick = { clicks++ },
                                    modifier = Modifier.testTag("capsule-$index"),
                                )
                            }
                            Box(Modifier.size(40.dp).testTag("plain").focusable())
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("capsule-0").requestFocus()
        compose.waitForIdle()
        frames.pass()
        played.clear()
    }

    private fun press(key: Key): List<UiSound> {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
        frames.pass()
        return played.toList().also { played.clear() }
    }

    @Test
    fun movingBetweenCapsulesPlaysBasicNavOnce() {
        capsules()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionRight))
        compose.onNodeWithTag("capsule-1").assertIsFocused()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionLeft))
        compose.onNodeWithTag("capsule-0").assertIsFocused()
    }

    @Test
    fun pressingAtAnEdgePlaysFailedNavAndKeepsFocus() {
        capsules()
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionLeft))
        compose.onNodeWithTag("capsule-0").assertIsFocused()
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionUp))
    }

    @Test
    fun okOnACapsulePlaysTheDefaultActivation() {
        capsules()
        assertEquals(listOf(UiSound.DEFAULT_OK), press(Key.DirectionCenter))
        assertEquals(1, clicks)
    }

    @Test
    fun okOnSomethingThatIsNotClickablePlaysNothing() {
        capsules()
        compose.onNodeWithTag("plain").requestFocus()
        compose.waitForIdle()
        frames.pass()
        played.clear()
        assertEquals(emptyList<UiSound>(), press(Key.DirectionCenter))
    }

    @Test
    fun navigationSoundsOffLeavesFocusToCompose() {
        settings = SoundSettings(navigationSounds = false)
        capsules()
        assertEquals(emptyList<UiSound>(), press(Key.DirectionRight))
        compose.onNodeWithTag("capsule-1").assertIsFocused()
        assertEquals(listOf(UiSound.DEFAULT_OK), press(Key.DirectionCenter))
    }
}
