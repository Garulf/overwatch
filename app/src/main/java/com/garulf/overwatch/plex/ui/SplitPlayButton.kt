package com.garulf.overwatch.plex.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.split.SplitButton
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.SplitTone
import com.garulf.overwatch.ui.split.toneColor

fun primaryButtonColor(resuming: Boolean): Color = toneColor(if (resuming) SplitTone.RESUME else SplitTone.PLAY)

fun PlayButtonModel.toSplitUi(): SplitButtonUi<PlayOption, PlayAction> = SplitButtonUi(
    label = label,
    tone = if (resuming) SplitTone.RESUME else SplitTone.PLAY,
    default = default,
    rows = rows.map {
        when (it) {
            PlayRow.Divider -> SplitRow.Divider
            is PlayRow.Pick -> SplitRow.Pick(it.option, it.label, it.tag)
            is PlayRow.Action -> SplitRow.Action(it.action, it.label, it.tag)
        }
    },
)

@Composable
fun SplitPlayButton(
    model: PlayButtonModel,
    onPlay: () -> Unit,
    modals: SplitModalState,
    modifier: Modifier = Modifier,
) {
    val ui = remember(model) { model.toSplitUi() }
    SplitButton(ui, onPlay, modals, modifier)
}
