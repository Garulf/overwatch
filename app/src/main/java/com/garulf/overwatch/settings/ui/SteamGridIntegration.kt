package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class GridActions(
    val enabled: Flow<Boolean> = flowOf(false),
    val rejected: Flow<Boolean> = flowOf(false),
    val setKey: (String?) -> String? = { null },
)

@Composable
internal fun SteamGridIntegration(actions: GridActions) {
    val enabled by actions.enabled.collectAsState(false)
    val rejected by actions.rejected.collectAsState(false)
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val row = remember { FocusRequester() }
    LaunchedEffect(refocus) {
        if (refocus) {
            withFrameNanos {}
            row.requestFocusIfAttached()
            refocus = false
        }
    }
    val close = {
        editing = false
        error = null
        refocus = true
    }
    SettingRow(
        title = "SteamGridDB",
        subtitle = when {
            !enabled -> "Add a key to find missing Moonlight artwork"
            rejected -> "Key rejected by SteamGridDB"
            else -> "Automatic Moonlight artwork enabled"
        },
        modifier = Modifier.focusRequester(row),
        onClick = { editing = !editing },
    )
    if (!editing) return
    TextEntryPanel(
        title = if (enabled) "Replace SteamGridDB API key" else "SteamGridDB API key",
        initial = "",
        hint = "Get a key at steamgriddb.com/profile/preferences/api. Missing artwork is looked up by game title or Steam app ID.",
        error = error,
        secret = true,
        onSubmit = { text ->
            error = actions.setKey(text)
            if (error == null) close()
        },
        onClose = close,
    )
    if (enabled) SettingRow(title = "Remove SteamGridDB key", onClick = { removing = true })
    if (removing) {
        ConfirmDialog(
            title = "Remove SteamGridDB key?",
            prompt = "This TV will stop looking up missing game artwork on SteamGridDB.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = false
                actions.setKey(null)
                close()
            },
            onCancel = { removing = false },
        )
    }
}
