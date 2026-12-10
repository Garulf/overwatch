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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.plex.ui.SplitPlayButton
import com.garulf.overwatch.plex.ui.toSplitUi
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE
import com.garulf.overwatch.ui.split.GearButton
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SplitModals
import com.garulf.overwatch.ui.split.rememberSplitModalState
import androidx.compose.foundation.layout.Box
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
    private val actions = mutableListOf<PlayAction>()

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
            val modals = rememberSplitModalState()
            Box {
                SplitPlayButton(current, onPlay = {}, modals = modals)
                GearButton(modals)
                SplitModals(
                    ui = current.toSplitUi(),
                    choicesTitle = PLEX_CHOICES_TITLE,
                    itemTitle = "Arrival",
                    modals = modals,
                    onPick = { picks += it; current = current.copy(default = it) },
                    onAction = { actions += it },
                )
            }
        }
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun openModal() {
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
    fun rightThenOkOpensHowToWatch() {
        show()
        rule.onNodeWithTag(SPLIT_MAIN_TAG).requestFocusForTest()
        press(Key.DirectionRight)
        rule.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithText("How to watch").assertExists()
        rule.onNodeWithText("Play from beginning").assertExists()
    }

    @Test
    fun backClosesModalFirst() {
        openModal()
        rule.onNodeWithText("Play from beginning").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText("Play from beginning").assertDoesNotExist()
        rule.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
    }

    @Test
    fun pickMovesCheckAndCloses() {
        openModal()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(PlayOption.FROM_START), picks)
        rule.onNodeWithText("Play from beginning").assertDoesNotExist()
        press(Key.DirectionCenter)
        rule.onAllNodesWithText("\u2713").assertCountEquals(1)
        rule.onNodeWithText("Play from beginning").assertIsFocused()
    }

    @Test
    fun downFromCancelKeepsFocusInTheModal() {
        openModal()
        repeat(5) { press(Key.DirectionDown) }
        rule.onNodeWithText("Cancel").assertIsFocused()
    }

    @Test
    fun gearOpensActionsAndRunsOne() {
        show()
        rule.onNodeWithTag(SPLIT_GEAR_TAG).requestFocusForTest()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Arrival").assertExists()
        rule.onNodeWithText("Mark as watched").performClick()
        rule.waitForIdle()
        assertEquals(listOf(PlayAction.MARK_WATCHED), actions)
        rule.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()
    }
}
