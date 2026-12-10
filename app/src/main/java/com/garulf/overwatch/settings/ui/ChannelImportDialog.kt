package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelParse

private const val HANDLE_ADVICE = "Handles can't be looked up; use channel IDs."

private fun plural(count: Int, one: String, many: String) = if (count == 1) one else many

internal fun channelImportLines(parse: ChannelParse): List<String> = listOfNotNull(
    if (parse.seeds.isEmpty()) {
        "No channel IDs found."
    } else {
        "Add ${parse.seeds.size} YouTube ${plural(parse.seeds.size, "channel", "channels")} to this TV?"
    },
    parse.handles.takeIf { it > 0 }?.let { "$it ${plural(it, "handle", "handles")} skipped. $HANDLE_ADVICE" },
    parse.unreadable.takeIf { it > 0 }?.let { "$it ${plural(it, "line", "lines")} not understood." },
)

internal fun channelAddMessage(result: AddResult): String = buildString {
    append("Added ${result.added} ${plural(result.added, "channel", "channels")}.")
    if (result.alreadyThere > 0) append(" ${result.alreadyThere} already added.")
    if (result.overLimit > 0) append(" ${result.overLimit} left out (200-channel limit).")
}

@Composable
fun ChannelImportDialog(parse: ChannelParse, onAdd: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        val firstButton = remember { FocusRequester() }
        LaunchedEffect(Unit) { firstButton.requestFocusIfAttached() }
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            channelImportLines(parse).forEach { DialogText(it) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (parse.seeds.isEmpty()) {
                    DialogButton("Close", onCancel, Modifier.focusRequester(firstButton))
                } else {
                    DialogButton("Add", onAdd, Modifier.focusRequester(firstButton))
                    DialogButton("Cancel", onCancel)
                }
            }
        }
    }
}
