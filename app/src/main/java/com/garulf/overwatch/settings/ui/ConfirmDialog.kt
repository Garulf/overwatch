package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester

@Composable
internal fun ConfirmDialog(
    title: String,
    prompt: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    role: DialogRole = DialogRole.DESTRUCTIVE,
) {
    SettingsDialog(
        title = title,
        onDismiss = onCancel,
        buttons = { first ->
            DialogButton(confirmLabel, onConfirm, Modifier.focusRequester(first), role)
            DialogButton("Cancel", onCancel)
        },
    ) {
        DialogText(prompt, last = true)
    }
}
