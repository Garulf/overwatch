package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import com.garulf.overwatch.profile.ui.PinEntry

/** Back and Cancel are ignored while [busy], so a PIN check in flight always reports back to an open dialog. */
@Composable
internal fun PinDialog(
    title: String,
    prompt: String,
    message: String?,
    busy: Boolean,
    onComplete: (String) -> Unit,
    onClose: () -> Unit,
    keepDotsWhileBusy: Boolean = false,
    onDigitTyped: () -> Unit = {},
) {
    SettingsDialogFrame(title, onDismiss = { if (!busy) onClose() }) {
        PinEntry(
            title = prompt,
            message = message,
            enabled = !busy,
            onComplete = onComplete,
            onClose = onClose,
            keepDotsWhileDisabled = keepDotsWhileBusy,
            onDigitTyped = onDigitTyped,
        )
    }
}
