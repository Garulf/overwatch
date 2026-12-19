package com.garulf.overwatch.home

import androidx.compose.runtime.Composable
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.ModalRow

internal enum class RecentAction { OPEN, RESUME, DETAILS, REMOVE }

internal fun recentActions(entry: ShelfItem) = buildList {
    if (entry is MediaShelfEntry) {
        if (entry.canResume) add(ModalRow(RecentAction.RESUME, "Resume", style = MenuActionStyle.PLAY))
        add(ModalRow(RecentAction.DETAILS, "Details and playback options"))
    } else {
        val label = (entry as? ResumeShelfEntry)?.card?.action ?: "Play"
        add(ModalRow(RecentAction.OPEN, label, style = MenuActionStyle.PLAY))
    }
    add(ModalRow(RecentAction.REMOVE, "Remove from Recent"))
}

@Composable
internal fun RecentOptions(
    title: String,
    entry: ShelfItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onResume: (MediaShelfEntry) -> Unit,
    onDetails: (MediaShelfEntry) -> Unit,
    onRemove: () -> Unit,
) {
    SettingsOverlay(onDismiss = onDismiss) {
        ChoiceModal(
            title = title,
            groups = listOf(recentActions(entry)),
            onDismiss = onDismiss,
            onChoose = { action ->
                onDismiss()
                when (action) {
                    RecentAction.OPEN -> onOpen()
                    RecentAction.RESUME -> onResume(entry as MediaShelfEntry)
                    RecentAction.DETAILS -> onDetails(entry as MediaShelfEntry)
                    RecentAction.REMOVE -> onRemove()
                }
            },
        )
    }
}
