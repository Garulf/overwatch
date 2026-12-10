package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.ui.split.actionGroups
import com.garulf.overwatch.ui.split.SplitTone
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaySplitUiTest {
    private fun model(resuming: Boolean = false) = PlayButtonModel(
        label = if (resuming) "Resume" else "Play",
        how = "in the Plex app",
        default = PlayOption.FROM_START,
        rows = listOf(
            PlayRow.Pick(PlayOption.RESUME, "Resume", "12 MIN LEFT"),
            PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
            PlayRow.Divider,
            PlayRow.Action(PlayAction.AUDIO_SUBTITLES, "Audio and subtitles...", null),
            PlayRow.Action(PlayAction.MARK_WATCHED, "Mark as watched"),
        ),
        resuming = resuming,
    )

    @Test
    fun plexModelKeepsRowsInOrder() {
        val ui = model().toSplitUi()
        assertEquals(
            listOf<SplitRow<PlayOption, PlayAction>>(
                SplitRow.Pick(PlayOption.RESUME, "Resume", "12 MIN LEFT"),
                SplitRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
                SplitRow.Divider,
                SplitRow.Action(PlayAction.AUDIO_SUBTITLES, "Audio and subtitles...", null),
                SplitRow.Action(PlayAction.MARK_WATCHED, "Mark as watched", null),
            ),
            ui.rows,
        )
        assertEquals("Play", ui.label)
        assertEquals(true, ui.enabled)
    }

    @Test
    fun actionsAreOneGroup() {
        val groups = model().toSplitUi().actionGroups()
        assertEquals(1, groups.size)
        assertEquals(listOf("Audio and subtitles...", "Mark as watched"), groups.single().map { it.label })
    }

    @Test
    fun resumingMapsToResumeTone() {
        assertEquals(SplitTone.RESUME, model(resuming = true).toSplitUi().tone)
    }

    @Test
    fun notResumingMapsToPlayTone() {
        assertEquals(SplitTone.PLAY, model(resuming = false).toSplitUi().tone)
    }

    @Test
    fun defaultCarriedOver() {
        assertEquals(PlayOption.FROM_START, model().toSplitUi().default)
    }
}
