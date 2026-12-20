package com.garulf.overwatch.ui.split

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.howInfo

private val PLAY_ROW_PADDING = 12.dp
private val BUTTON_TO_INFO = 12.dp
private val INFO_GAP = 15.dp
private val PlayRowTint = Color(0x400E141B)

/**
 * A page's play row in Steam's layout: the split button, then the info items led by how it plays,
 * then the gear at the far end. [buttons] sit right of the split button; [info] adds the page's own items after the how item.
 */
@Composable
fun <P, A> PlayBar(
    ui: SplitButtonUi<P, A>?,
    how: String?,
    onPlay: () -> Unit,
    modals: SplitModalState,
    playFocus: FocusRequester,
    modifier: Modifier = Modifier,
    onStop: () -> Unit = {},
    buttons: @Composable RowScope.() -> Unit = {},
    info: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .zIndex(1f)
            .fillMaxWidth()
            .background(PlayRowTint)
            .padding(horizontal = PAGE_EDGE, vertical = PLAY_ROW_PADDING)
            .heightIn(min = SPLIT_BUTTON_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(BUTTON_TO_INFO),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui != null) {
            val hold: (() -> Unit)? = if (ui.actionGroups().isEmpty()) null else modals::openFromPlay
            SplitButton(ui, onPlay, modals, Modifier.focusRequester(playFocus), onStop, onLongClick = hold)
        }
        buttons()
        Row(horizontalArrangement = Arrangement.spacedBy(INFO_GAP), verticalAlignment = Alignment.CenterVertically) {
            val howItem = if (ui != null && how != null) howInfo(how, ui.enabled) else null
            howItem?.let { InfoItem(it.label, it.value) }
            info()
        }
        if (ui != null) SplitGear(ui, modals)
    }
}
