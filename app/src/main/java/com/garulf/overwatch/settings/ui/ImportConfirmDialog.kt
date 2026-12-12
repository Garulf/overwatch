package com.garulf.overwatch.settings.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.backup.BackupSummary
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.formatSavedAt
import com.garulf.overwatch.backup.summarize
import java.time.ZoneId
import java.util.Locale

const val IMPORT_WARNING =
    "Importing replaces this TV's settings. Your current settings are saved first so you can undo."
const val TOO_NEW_MESSAGE = "This backup is from a newer version of Overwatch."
const val INVALID_MESSAGE = "This file isn't an Overwatch backup."
private const val IMPORT_TITLE = "Import backup?"
private const val CANT_IMPORT_TITLE = "Can't import"

fun importResultMessage(result: ImportResult): String =
    when (result) {
        is ImportResult.Applied -> "Imported. Undo with ${result.undoFile}"
        is ImportResult.TooNew -> TOO_NEW_MESSAGE
        is ImportResult.Invalid -> INVALID_MESSAGE
    }

@Composable
fun ImportConfirmDialog(preview: DecodeResult, onImport: () -> Unit, onCancel: () -> Unit) {
    when (preview) {
        is DecodeResult.Ok -> {
            val context = LocalContext.current
            val summary = summarize(preview.backup)
            val savedAt = formatSavedAt(
                summary.exportedAt,
                ZoneId.systemDefault(),
                DateFormat.is24HourFormat(context),
                Locale.getDefault(),
            )
            SettingsDialog(
                title = IMPORT_TITLE,
                onDismiss = onCancel,
                buttons = { first ->
                    DialogButton("Import", onImport, Modifier.focusRequester(first), DialogRole.PRIMARY)
                    DialogButton("Cancel", onCancel)
                },
            ) {
                DialogText(*summaryLines(summary, savedAt).toTypedArray())
                DialogText(IMPORT_WARNING, last = true)
            }
        }
        is DecodeResult.TooNew -> CantImportDialog(TOO_NEW_MESSAGE, onCancel)
        is DecodeResult.Invalid -> CantImportDialog(INVALID_MESSAGE, onCancel)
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
