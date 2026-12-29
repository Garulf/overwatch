package com.garulf.overwatch.next.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.games.ui.PROPERTIES_CLOSE_TAG
import com.garulf.overwatch.games.ui.STEAM_ART_FIELD_TAG
import com.garulf.overwatch.games.ui.SteamArtField
import com.garulf.overwatch.games.ui.SteamIdInput
import com.garulf.overwatch.games.ui.parseSteamIdInput
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogText
import com.garulf.overwatch.settings.ui.EntryField
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.settings.ui.SettingsDialog

private val LABEL_WIDTH = 130.dp

@Composable
internal fun GamePropertiesDialog(rows: List<Pair<String, String>>, steamArt: SteamArtField?, onClose: () -> Unit) {
    SettingsDialog(
        title = "Properties",
        onDismiss = onClose,
        buttons = { first -> DialogButton("Close", onClose, Modifier.focusRequester(first).testTag(PROPERTIES_CLOSE_TAG)) },
    ) {
        rows.forEach { (label, value) -> PropertyRow(label, value) }
        steamArt?.let { SteamArtRows(it) }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    val tokens = LocalNextTokens.current
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(label, style = NextType.body.copy(color = tokens.dim), modifier = Modifier.width(LABEL_WIDTH))
        BasicText(
            value,
            style = NextType.body.copy(color = tokens.screen),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SteamArtRows(field: SteamArtField) {
    var text by remember { mutableStateOf(field.initial) }
    var invalid by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun save(typed: String) {
        val input = parseSteamIdInput(typed)
        invalid = input == SteamIdInput.Invalid
        if (!invalid) field.onSave(input)
    }
    Spacer(Modifier.height(14.dp))
    DialogText("Steam app ID for the art and details. Leave it empty to match by name.", last = true)
    EntryField(
        text = text,
        onTextChange = {
            text = it
            invalid = false
        },
        secret = false,
        onDone = { focusManager.moveFocus(FocusDirection.Down) },
        modifier = Modifier.testTag(STEAM_ART_FIELD_TAG),
    )
    if (invalid) DialogText("Use digits only, for example 1145360.", last = true)
    SettingRow("Save app ID") { save(text) }
    SettingRow("Don't use Steam art and details") { field.onSave(SteamIdInput.None) }
}
