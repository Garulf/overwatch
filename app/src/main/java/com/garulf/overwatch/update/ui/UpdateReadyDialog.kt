package com.garulf.overwatch.update.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.garulf.overwatch.settings.ui.ConfirmDialog
import com.garulf.overwatch.settings.ui.DialogRole
import com.garulf.overwatch.ui.modal.LocalModalTracker
import com.garulf.overwatch.ui.modal.ModalTracker
import com.garulf.overwatch.update.Release

/** Asks about [release] once nothing else modal is on screen; [overlayOpen] covers the shell's own overlays. */
@Composable
fun UpdateReadyPrompt(
    release: Release?,
    overlayOpen: Boolean,
    onRestartNow: () -> Unit,
    onLater: () -> Unit,
) {
    val othersOpen = overlayOpen || LocalModalTracker.current.anyOpen
    if (release == null || othersOpen) return
    // The dialog registers itself as a modal; counting it would make it hide itself.
    CompositionLocalProvider(LocalModalTracker provides remember { ModalTracker() }) {
        UpdateReadyDialog(release, onRestartNow, onLater)
    }
}

@Composable
internal fun UpdateReadyDialog(release: Release, onRestartNow: () -> Unit, onLater: () -> Unit) {
    ConfirmDialog(
        title = "Update Ready",
        prompt = "Overwatch ${release.version.name} is ready to install. Overwatch will restart.",
        confirmLabel = "Restart Now",
        onConfirm = onRestartNow,
        onCancel = onLater,
        role = DialogRole.PRIMARY,
        cancelLabel = "Later",
    )
}
