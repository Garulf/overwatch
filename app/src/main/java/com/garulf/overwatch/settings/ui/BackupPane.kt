package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.ui.SwitchThumb
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class BackupActions(
    val folderPath: String,
    val export: suspend (includeSecrets: Boolean) -> String,
    val list: suspend () -> List<BackupEntry>,
    val preview: suspend (name: String) -> DecodeResult,
    val import: suspend (name: String) -> ImportResult,
    val showMessage: (String) -> Unit,
    val share: ShareActions = ShareActions.Unavailable,
    val copy: CopyFromTvActions = CopyFromTvActions.Unavailable,
) {
    companion object {
        val Unavailable = BackupActions(
            folderPath = "",
            export = { "" },
            list = { emptyList() },
            preview = { DecodeResult.Invalid("unavailable") },
            import = { ImportResult.Invalid("unavailable") },
            showMessage = {},
        )
    }
}

private class PendingImport(val name: String, val preview: DecodeResult)

@Composable
internal fun BackupPane(actions: BackupActions) {
    var sharing by remember { mutableStateOf(false) }
    var refocusShare by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var refocusCopy by remember { mutableStateOf(false) }
    val copyRow = remember { FocusRequester() }
    val shareRow = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var includeSecrets by remember { mutableStateOf(false) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<BackupEntry>>(emptyList()) }
    var pending by remember { mutableStateOf<PendingImport?>(null) }
    var refocusImport by remember { mutableStateOf(false) }
    val importRow = remember { FocusRequester() }

    suspend fun refreshEntries() {
        attempt(actions, "Couldn't list the backup folder") { entries = actions.list() }
    }

    LaunchedEffect(listOpen) { if (listOpen) refreshEntries() }
    LaunchedEffect(refocusShare) {
        if (!refocusShare) return@LaunchedEffect
        withFrameNanos {}
        shareRow.requestFocusIfAttached()
        refocusShare = false
    }
    LaunchedEffect(refocusCopy) {
        if (!refocusCopy) return@LaunchedEffect
        withFrameNanos {}
        copyRow.requestFocusIfAttached()
        refocusCopy = false
    }
    LaunchedEffect(refocusImport) {
        if (!refocusImport) return@LaunchedEffect
        withFrameNanos {}
        importRow.requestFocusIfAttached()
        refocusImport = false
    }

    SettingRow(
        title = "Export to file",
        subtitle = savedName?.let { "Saved $it" } ?: actions.folderPath,
        onClick = {
            scope.launch {
                attempt(actions, "Couldn't save the backup") {
                    val name = actions.export(includeSecrets)
                    savedName = name
                    actions.showMessage("Saved $name")
                    if (listOpen) refreshEntries()
                }
            }
        },
    )
    if (savedName != null) InfoRow("Folder", actions.folderPath)
    SettingRow(
        title = "Import from file",
        subtitle = "Files in the backup folder",
        onClick = { listOpen = !listOpen },
        modifier = Modifier.focusRequester(importRow),
    )
    if (listOpen) {
        if (entries.isEmpty()) InfoRow("No backup files yet")
        entries.forEach { entry ->
            SettingRow(
                title = entry.name,
                subtitle = entry.describe(),
                onClick = {
                    scope.launch {
                        attempt(actions, "Couldn't read that file") {
                            pending = PendingImport(entry.name, actions.preview(entry.name))
                        }
                    }
                },
            )
        }
    }
    SettingRow(
        title = "Include sign-ins and keys",
        subtitle = "Adds saved sign-ins and API keys to exported files",
        trailing = { SwitchThumb(includeSecrets) },
        onClick = { includeSecrets = !includeSecrets },
    )
    SettingRow(
        title = "Share over network",
        subtitle = "Download or upload a backup from a phone or computer",
        onClick = { sharing = true },
        modifier = Modifier.focusRequester(shareRow),
    )
    SettingRow(
        title = "Copy from another TV",
        subtitle = "Open Share over network on the other TV first.",
        onClick = { copying = !copying },
        modifier = Modifier.focusRequester(copyRow),
    )
    if (copying) {
        CopyFromTvPanel(
            actions = actions.copy,
            onClose = {
                copying = false
                refocusCopy = true
            },
        )
    }
    if (sharing) {
        ShareOverNetworkScreen(
            actions = actions.share,
            includeSecrets = includeSecrets,
            onClose = {
                sharing = false
                refocusShare = true
            },
        )
    }

    pending?.let { request ->
        val close = {
            pending = null
            refocusImport = true
        }
        ImportConfirmDialog(
            preview = request.preview,
            onImport = {
                close()
                scope.launch { attempt(actions, "Couldn't import that file") { reportImport(actions, request.name) } }
            },
            onCancel = close,
        )
    }
}

private suspend fun reportImport(actions: BackupActions, name: String) {
    val message = when (val result = actions.import(name)) {
        is ImportResult.Applied -> "Imported. Undo with ${result.undoFile}"
        is ImportResult.TooNew -> TOO_NEW_MESSAGE
        is ImportResult.Invalid -> INVALID_MESSAGE
    }
    actions.showMessage(message)
}

private fun BackupEntry.describe(): String =
    "${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(modifiedAt))}, ${size / 1024 + 1} KB"

private suspend fun attempt(actions: BackupActions, failure: String, block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        actions.showMessage(failure)
    }
}
