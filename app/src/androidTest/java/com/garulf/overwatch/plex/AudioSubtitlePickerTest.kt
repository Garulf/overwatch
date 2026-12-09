package com.garulf.overwatch.plex

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.ui.AudioSubtitlePicker
import org.junit.Rule
import org.junit.Test

class AudioSubtitlePickerTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun upAndLeftFromTheFirstRowStayInThePicker() {
        rule.setContent {
            AudioSubtitlePicker(
                streams = listOf(
                    PlexStream(1, StreamKind.AUDIO, "English", true),
                    PlexStream(2, StreamKind.AUDIO, "French", false),
                    PlexStream(3, StreamKind.SUBTITLE, "English", false),
                ),
                onChoose = { _, _ -> },
                onClose = {},
            )
        }
        rule.waitForIdle()
        repeat(2) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("English", useUnmergedTree = true).assertExists()
    }
}
