package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelParse

private const val HANDLE_ADVICE = "Handles can't be looked up; use channel IDs."
private const val ADD_CHANNELS_TITLE = "Add YouTube channels?"
private const val NOTHING_TO_ADD_TITLE = "Nothing to add"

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
    val empty = parse.seeds.isEmpty()
    SettingsDialog(
        title = if (empty) NOTHING_TO_ADD_TITLE else ADD_CHANNELS_TITLE,
        onDismiss = onCancel,
        buttons = { first ->
            if (empty) {
                DialogButton("Close", onCancel, Modifier.focusRequester(first), DialogRole.PRIMARY)
                DialogButtonSpace()
            } else {
                DialogButton("Add", onAdd, Modifier.focusRequester(first), DialogRole.PRIMARY)
                DialogButton("Cancel", onCancel)
            }
        },
    ) {
        val lines = channelImportLines(parse)
        lines.forEachIndexed { index, line -> DialogText(line, last = index == lines.lastIndex) }
    }
}
