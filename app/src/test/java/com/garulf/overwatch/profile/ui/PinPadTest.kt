package com.garulf.overwatch.profile.ui

import android.app.Application
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PinPadTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val digits = mutableListOf<Int>()
    private var deletes = 0

    private fun render(enabled: Boolean = true, message: String? = null) {
        compose.setContent {
            OverwatchTheme {
                PinPad("Enter Test Person's PIN", 0, message, enabled, { digits += it }, { deletes++ })
            }
        }
        compose.waitForIdle()
    }

    private fun press(keys: List<Key>) {
        keys.forEach { key ->
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongMessageInANarrowPadWrapsAboveTheKeys() {
        compose.setContent {
            OverwatchTheme {
                PinPad(
                    "Enter Test Person's PIN", 0, "Too many tries. Try again in 30 s.", true, {}, {},
                    Modifier.width(150.dp),
                )
            }
        }
        compose.waitForIdle()
        val message = compose.onNodeWithText("Too many tries. Try again in 30 s.").getBoundsInRoot()
        val firstKey = compose.onNodeWithTag("pin:1").getBoundsInRoot()
        assertTrue("message $message did not wrap", message.height > 21.dp)
        assertTrue("message $message overlaps key $firstKey", message.bottom <= firstKey.top)
    }

    @Test
    fun digitsAndDelete() {
        render()
        listOf("pin:1", "pin:5", "pin:0").forEach { compose.onNodeWithTag(it).performClick() }
        compose.onNodeWithTag("pin:delete").performClick()
        assertEquals(listOf(1, 5, 0), digits)
        assertEquals(1, deletes)
    }

    @Test
    fun hardwareDigitKeys() {
        render()
        press(listOf(Key.Three, Key.Zero, Key.Nine, Key.Backspace))
        assertEquals(listOf(3, 0, 9), digits)
        assertEquals(1, deletes)
    }

    @Test
    fun disabledIgnoresInput() {
        render(enabled = false)
        compose.onNodeWithTag("pin:1").performClick()
        compose.onNodeWithTag("pin:delete").performClick()
        press(listOf(Key.Two, Key.Backspace))
        assertEquals(emptyList<Int>(), digits)
        assertEquals(0, deletes)
    }

    @Test
    fun showsTitleAndMessage() {
        render(message = "Wrong PIN.")
        compose.onNodeWithText("Enter Test Person's PIN").assertExists()
        compose.onNodeWithText("Wrong PIN.").assertExists()
    }
}
