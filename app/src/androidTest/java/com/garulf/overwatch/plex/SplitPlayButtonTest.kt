package com.garulf.overwatch.plex

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.plex.ui.SplitPlayButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SplitPlayButtonTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val picks = mutableListOf<PlayOption>()

    private val model = PlayButtonModel(
        label = "Resume",
        how = "in the Plex app",
        default = PlayOption.RESUME,
        rows = listOf(
            PlayRow.Pick(PlayOption.RESUME, "Resume", "18 MIN LEFT"),
            PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
            PlayRow.Pick(PlayOption.PLEX_APP, "Play in Plex app", null),
            PlayRow.Divider,
            PlayRow.Action(PlayAction.MARK_WATCHED, "Mark as watched"),
        ),
    )

    private fun show() {
        rule.setContent {
            var current by remember { mutableStateOf(model) }
            SplitPlayButton(
                current,
                onPlay = {},
                onPick = { picks += it; current = current.copy(default = it) },
                onAction = {},
            )
        }
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun openDropdown() {
        show()
        rule.onNodeWithTag(SPLIT_MAIN_TAG).requestFocusForTest()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
    }

    private fun SemanticsNodeInteraction.requestFocusForTest() {
        requestFocus()
        rule.waitForIdle()
    }

    @Test
    fun rightThenOkOpensDropdown() {
        show()
        rule.onNodeWithTag(SPLIT_MAIN_TAG).requestFocusForTest()
        press(Key.DirectionRight)
        rule.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Play from beginning").assertExists()
    }

    @Test
    fun backClosesDropdownFirst() {
        openDropdown()
        rule.onNodeWithText("Play from beginning").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText("Play from beginning").assertDoesNotExist()
        rule.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
    }

    @Test
    fun pickMovesCheckAndCloses() {
        openDropdown()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(PlayOption.FROM_START), picks)
        rule.onNodeWithText("Play from beginning").assertDoesNotExist()
        press(Key.DirectionCenter)
        rule.onAllNodesWithText("\u2713").assertCountEquals(1)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(PlayOption.FROM_START, PlayOption.FROM_START), picks)
    }

    @Test
    fun downFromTheLastRowKeepsFocusInTheDropdown() {
        openDropdown()
        repeat(5) { press(Key.DirectionDown) }
        rule.onNodeWithText("Mark as watched").assertIsFocused()
    }
}
