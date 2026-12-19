package com.garulf.overwatch.settings.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.backup.BackupSummary
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.RestoreOptions
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.backup.SELECTIVE_NOTE
import com.garulf.overwatch.backup.formatSavedAt
import com.garulf.overwatch.backup.summarize
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.time.ZoneId
import java.util.Locale

const val IMPORT_WARNING = "Overwatch saves a backup of your current settings before importing."
const val TOO_NEW_MESSAGE = "This backup is from a newer version of Overwatch."
const val INVALID_MESSAGE = "This file isn't an Overwatch backup."
private const val IMPORT_TITLE = "Import backup?"
private const val CANT_IMPORT_TITLE = "Can't import"

fun importResultMessage(result: ImportResult): String =
    when (result) {
        is ImportResult.Applied -> "Imported. Undo with ${result.undoFile}"
        is ImportResult.TooNew -> TOO_NEW_MESSAGE
        is ImportResult.Invalid -> if (result.selectionError) result.reason else INVALID_MESSAGE
    }

@Composable
fun ImportConfirmDialog(preview: DecodeResult, onImport: (RestoreRequest) -> Unit, onCancel: () -> Unit) {
    when (preview) {
        is DecodeResult.Ok -> ReviewBackup(preview, onImport, onCancel)
        is DecodeResult.TooNew -> CantImportDialog(TOO_NEW_MESSAGE, onCancel)
        is DecodeResult.Invalid -> CantImportDialog(INVALID_MESSAGE, onCancel)
    }
}

@Composable
private fun ReviewBackup(preview: DecodeResult.Ok, onImport: (RestoreRequest) -> Unit, onCancel: () -> Unit) {
    val options = preview.options
    if (options.fullUnavailable != null && options.categories.none { it.unavailable == null }) {
        CantImportDialog(options.fullUnavailable, onCancel)
        return
    }
    var selection by remember(preview) { mutableStateOf(options.initial) }
    var choosing by remember(preview) { mutableStateOf(options.refusal(options.initial) != null) }
    if (choosing) {
        CategoryPicker(
            options, selection,
            onReview = { selection = it; choosing = false },
            onBack = { if (options.refusal(selection) != null) onCancel() else choosing = false },
        )
        return
    }

    val context = LocalContext.current
    val summary = remember(preview) { summarize(preview.backup) }
    val savedAt = formatSavedAt(
        summary.exportedAt, ZoneId.systemDefault(), DateFormat.is24HourFormat(context), Locale.getDefault(),
    )
    SettingsDialog(
        title = IMPORT_TITLE,
        onDismiss = onCancel,
        buttons = { first ->
            DialogButton("Import", { onImport(RestoreRequest(preview, selection)) }, Modifier.focusRequester(first), DialogRole.PRIMARY)
            DialogButton("Choose categories", { choosing = true })
            DialogButton("Cancel", onCancel)
        },
    ) {
        if (selection == RestoreSelection.Full) {
            DialogText("Full import", options.fullDetail)
        } else {
            DialogText("Import only", options.categories.filter { it.category in selection }.joinToString(", ") { it.category.label })
            options.fullUnavailable?.let { DialogText(it) }
            DialogText(SELECTIVE_NOTE)
        }
        DialogText(IMPORT_WARNING)
        DialogText("In this backup", *summaryLines(summary, savedAt).toTypedArray(), last = true)
    }
}

@Composable
private fun CategoryPicker(
    options: RestoreOptions,
    selection: RestoreSelection,
    onReview: (RestoreSelection) -> Unit,
    onBack: () -> Unit,
) {
    var selected by remember { mutableStateOf((selection as? RestoreSelection.Only)?.categories.orEmpty()) }
    val first = remember { FocusRequester() }
    SettingsDialogFrame("Choose what to import", onBack) {
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        DialogText(options.fullUnavailable ?: SELECTIVE_NOTE)
        val unavailable = options.categories.mapNotNull { it.unavailable }.distinct()
        if (unavailable.isNotEmpty()) DialogText(*unavailable.toTypedArray())
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
            options.categories.filter { it.unavailable == null }.forEachIndexed { index, option ->
                val category = option.category
                ToggleRow(
                    category.label, option.detail, category in selected,
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                ) { checked -> selected = if (checked) selected + category else selected - category }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(21.dp)) {
            if (selected.isNotEmpty()) {
                DialogButton("Review (${selected.size})", { onReview(RestoreSelection.Only(selected)) }, role = DialogRole.PRIMARY)
            }
            if (options.fullUnavailable == null) DialogButton("Full import", { onReview(RestoreSelection.Full) })
            DialogButton("Back", onBack)
        }
    }
}

@Composable
private fun CantImportDialog(message: String, onClose: () -> Unit) {
    SettingsDialog(
        title = CANT_IMPORT_TITLE,
        onDismiss = onClose,
        buttons = { first ->
            DialogButton("Close", onClose, Modifier.focusRequester(first), DialogRole.PRIMARY)
            DialogButtonSpace()
        },
    ) {
        DialogText(message, last = true)
    }
}

internal fun summaryLines(s: BackupSummary, savedAt: String): List<String> = listOfNotNull(
    "From ${s.device}",
    "Saved $savedAt",
    "${s.profileCount} ${if (s.profileCount == 1) "profile" else "profiles"}",
    s.people.takeIf { it.isNotEmpty() }?.let { "People: ${it.joinToString(", ")}" },
    "${s.pinnedCount} pinned, ${s.hiddenCount} hidden",
    s.location?.let { "Weather: $it" },
    s.plexServer?.let { "Plex server: $it" },
    s.gameHost?.let { "Gaming PC: $it" },
    s.steamIdCount.takeIf { it > 0 }?.let { "Steam IDs: $it" },
    s.youtubeChannelCount.takeIf { it > 0 }?.let { "YouTube channels: $it" },
    s.playDefaultCount.takeIf { it > 0 }?.let { "$it PLAY ${if (it == 1) "default" else "defaults"}" },
    "Sign-ins and keys: ${if (s.includesSecrets) "included" else "not included"}",
)
