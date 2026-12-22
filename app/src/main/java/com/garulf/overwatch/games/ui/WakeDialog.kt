package com.garulf.overwatch.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogText
import com.garulf.overwatch.settings.ui.SettingsDialog

/** Covers the screen while a gaming PC wakes. Cancel and Back both stop waiting for it. */
@Composable
internal fun WakeDialog(hostName: String, onCancel: () -> Unit) {
    SettingsDialog(
        title = "Waking $hostName",
        onDismiss = onCancel,
        buttons = { first -> DialogButton("Cancel", onCancel, Modifier.focusRequester(first)) },
    ) {
        DialogText("This can take up to two minutes.", last = true)
    }
}
