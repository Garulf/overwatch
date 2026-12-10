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

@Composable
internal fun ConfirmDialog(prompt: String, confirmLabel: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DialogText(prompt)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(confirmLabel, onConfirm, Modifier.focusRequester(first))
                DialogButton("Cancel", onCancel)
            }
        }
    }
}
