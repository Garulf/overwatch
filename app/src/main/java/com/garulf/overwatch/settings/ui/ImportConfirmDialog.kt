package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import java.time.ZoneId
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.BackupSummary
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.formatSavedAt
import com.garulf.overwatch.backup.summarize
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

const val IMPORT_WARNING =
    "Importing replaces this TV's settings. Your current settings are saved first so you can undo."
const val TOO_NEW_MESSAGE = "This backup is from a newer version of Overwatch."
const val INVALID_MESSAGE = "This file isn't an Overwatch backup."

fun importResultMessage(result: ImportResult): String =
    when (result) {
        is ImportResult.Applied -> "Imported. Undo with ${result.undoFile}"
        is ImportResult.TooNew -> TOO_NEW_MESSAGE
        is ImportResult.Invalid -> INVALID_MESSAGE
    }

@Composable
fun ImportConfirmDialog(preview: DecodeResult, onImport: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        val firstButton = remember { FocusRequester() }
        LaunchedEffect(Unit) { firstButton.requestFocusIfAttached() }
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val context = LocalContext.current
            when (preview) {
                is DecodeResult.Ok -> {
                    val summary = summarize(preview.backup)
                    val savedAt = formatSavedAt(
                        summary.exportedAt,
                        ZoneId.systemDefault(),
                        DateFormat.is24HourFormat(context),
                        Locale.getDefault(),
                    )
                    summaryLines(summary, savedAt).forEach { DialogText(it) }
                    DialogText(IMPORT_WARNING, muted = true)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogButton("Import", onImport, Modifier.focusRequester(firstButton))
                        DialogButton("Cancel", onCancel)
                    }
                }
                is DecodeResult.TooNew -> {
                    DialogText(TOO_NEW_MESSAGE)
                    DialogButton("Close", onCancel, Modifier.focusRequester(firstButton))
                }
                is DecodeResult.Invalid -> {
                    DialogText(INVALID_MESSAGE)
                    DialogButton("Close", onCancel, Modifier.focusRequester(firstButton))
                }
            }
        }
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

@Composable
internal fun DialogText(text: String, muted: Boolean = false) {
    Text(
        text,
        color = if (muted) OverwatchColors.Muted else OverwatchColors.Text,
        fontSize = if (muted) 9.sp else 11.sp,
        modifier = Modifier.padding(top = if (muted) 6.dp else 0.dp),
    )
}

@Composable
internal fun DialogButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = label,
        color = if (focused) OverwatchColors.Background else OverwatchColors.Soft,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .background(if (focused) OverwatchColors.Text else OverwatchColors.Deep, RoundedCornerShape(5.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
