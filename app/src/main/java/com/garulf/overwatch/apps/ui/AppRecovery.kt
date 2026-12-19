package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.apps.AppDiscoveryIssue
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogRole
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.icon
import com.garulf.overwatch.ui.LibraryPrompt
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints

@Composable
internal fun AppRecovery(
    issue: AppDiscoveryIssue,
    retryFocus: FocusRequester,
    onRetry: () -> Unit,
    onSettings: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val waiting = issue == AppDiscoveryIssue.DELAYED
    LibraryPrompt(
        icon = MenuItem.APPS.icon,
        title = if (waiting) "Still looking for apps" else "Couldn’t load apps",
        message = if (waiting) "You can retry now or open Settings while Android checks for apps."
            else "Android didn’t return the list of installed apps. Try again or open Settings.",
    ) {
        Row(Modifier.padding(top = 20.dp).width(280.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogButton(
                "Retry", onRetry,
                Modifier.focusRequester(retryFocus)
                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                    .footerHints(FooterHint.ok("Retry")),
                role = DialogRole.PRIMARY,
            )
            DialogButton("Settings", onSettings, Modifier.footerHints(FooterHint.ok("Settings")))
        }
    }
}
