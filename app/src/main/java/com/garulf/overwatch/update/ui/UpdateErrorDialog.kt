package com.garulf.overwatch.update.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogButtonSpace
import com.garulf.overwatch.settings.ui.DialogRole
import com.garulf.overwatch.settings.ui.DialogText
import com.garulf.overwatch.settings.ui.SettingsDialog
import com.garulf.overwatch.update.UpdateError

/** Steam's single-button update error modal. */
@Composable
internal fun UpdateErrorDialog(error: UpdateError, onDismiss: () -> Unit) {
    SettingsDialog(
        title = "Update Error",
        onDismiss = onDismiss,
        buttons = { first ->
            DialogButton("Dismiss", onDismiss, Modifier.focusRequester(first), DialogRole.PRIMARY)
            DialogButtonSpace()
        },
    ) {
        DialogText(updateErrorMessage(error), last = true)
    }
}

internal fun updateErrorMessage(error: UpdateError): String = when (error) {
    UpdateError.NETWORK -> "Unable to download the required update. Please check your network connection and try again."
    UpdateError.RESTART_SIGNATURE -> "Update stopped. Overwatch Restart doesn't match this TV's signing key."
    UpdateError.DISK_FULL ->
        "An issue was encountered while updating. There is not enough storage space to complete the update. " +
            "Please free up some space and try updating again."
    UpdateError.RATE_LIMITED, UpdateError.VERIFY, UpdateError.SIGNATURE, UpdateError.INSTALL ->
        "An error was encountered during the update process, please try again."
}
