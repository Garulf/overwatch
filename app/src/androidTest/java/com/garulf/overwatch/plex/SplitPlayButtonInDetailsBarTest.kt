package com.garulf.overwatch.plex

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.plex.ui.SplitPlayButton
import com.garulf.overwatch.plex.ui.toSplitUi
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE
import com.garulf.overwatch.ui.split.GearButton
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SplitModals
import com.garulf.overwatch.ui.split.rememberSplitModalState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class SplitPlayButtonInDetailsBarTest {
    @get:Rule
    val rule = createComposeRule()

    private val model = PlayButtonModel(
        label = "Resume",
        how = "in the Plex app",
        default = PlayOption.RESUME,
        rows = listOf(
            PlayRow.Pick(PlayOption.RESUME, "Resume", "18 MIN LEFT"),
            PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
            PlayRow.Pick(PlayOption.PLEX_APP, "Play in Plex app", null),
            PlayRow.Divider,
            PlayRow.Action(PlayAction.AUDIO_SUBTITLES, "Audio and subtitles...", "English"),
            PlayRow.Action(PlayAction.MARK_WATCHED, "Mark as watched"),
        ),
    )

    private fun show() {
        rule.setContent {
            val modals = rememberSplitModalState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.size(260.dp, 70.dp)) { SplitPlayButton(model, onPlay = {}, modals = modals) }
                GearButton(modals)
                SplitModals(model.toSplitUi(), PLEX_CHOICES_TITLE, "Arrival", modals, onPick = {}, onAction = {})
            }
        }
    }

    @Test
    fun everyChoiceRowIsDisplayedOverTheDetailsBar() {
        show()
        rule.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        rule.onAllNodesWithText("Resume").assertCountEquals(2)
        listOf("How to watch", "Play from beginning", "Play in Plex app", "Cancel")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun everyActionRowIsDisplayedOverTheDetailsBar() {
        show()
        rule.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        rule.waitForIdle()
        listOf("Arrival", "Audio and subtitles...", "Mark as watched", "Cancel")
            .forEach { rule.onNodeWithText(it).assertIsDisplayed() }
    }
}
