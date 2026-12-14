package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.requestFocusIfAttached

/** A setting with a fixed set of values: a dropdown button that opens Steam's list picker. */
@Composable
internal fun <T> ValueRow(
    title: String,
    options: List<T>,
    current: T,
    label: (T) -> String,
    onPick: (T) -> Unit,
    subtitle: String? = null,
    leading: @Composable () -> Unit = {},
    buttonLeading: @Composable () -> Unit = {},
    description: (T) -> String? = { null },
) {
    var picking by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    LaunchedEffect(refocus) {
        if (!refocus) return@LaunchedEffect
        withFrameNanos {}
        row.requestFocusIfAttached()
        refocus = false
    }
    SettingRow(
        title = title,
        subtitle = subtitle,
        leading = leading,
        trailing = { focused -> DropDownButton(label(current), focused, buttonLeading) },
        modifier = Modifier.focusRequester(row),
        onClick = { picking = true },
    )
    if (picking) {
        val close = {
            picking = false
            refocus = true
        }
        SettingsOverlay(onDismiss = close) {
            ChoiceModal(
                title = title,
                groups = listOf(options.map { ModalRow(it, label(it), tag = description(it), current = it == current) }),
                onChoose = {
                    close()
                    if (it != current) onPick(it)
                },
                onDismiss = close,
            )
        }
    }
}
