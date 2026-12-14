package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.modal.RowFocusFill
import com.garulf.overwatch.ui.modal.RowFocusText
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.modal.RegisterModal

private val PanelFill = Color(0xFF1F252C)
private val LABEL_WIDTH = 150.dp

const val PROPERTIES_CLOSE_TAG = "properties-close"

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PropertiesPanel(
    rows: List<Pair<String, String>>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    steamArt: SteamArtField? = null,
) {
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { closeFocus.requestFocusIfAttached() }
    BackHandler(onBack = onClose)
    RegisterModal()

    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(420.dp)
                .background(PanelFill)
                .border(1.dp, OverwatchColors.Segment)
                .padding(16.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup(),
        ) {
            Text("PROPERTIES", color = OverwatchColors.Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            rows.forEach { (label, value) -> PropertyRow(label, value) }
            steamArt?.let { SteamArtRow(it) }
            CloseRow(onClose, Modifier.padding(top = 10.dp).focusRequester(closeFocus))
        }
    }
}

/**
 * The Steam app supplying art and details for a host app Steam did not match by name; [initial] is the id in use, blank for none.
 * A blank field is the automatic match and 0 turns Steam art and details off.
 */
class SteamArtField(val initial: String, val onSave: (SteamIdInput) -> Unit)

private val OPEN_KEYBOARD_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

const val STEAM_ART_FIELD_TAG = "steam-art-field"

@Composable
private fun SteamArtRow(field: SteamArtField) {
    var text by remember { mutableStateOf(field.initial) }
    var focused by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val save = {
        keyboard?.hide()
        val input = parseSteamIdInput(text)
        invalid = input == SteamIdInput.Invalid
        if (!invalid) field.onSave(input)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Steam art and details", color = OverwatchColors.Muted, fontSize = 11.sp, modifier = Modifier.width(LABEL_WIDTH))
        BasicTextField(
            value = text,
            onValueChange = { text = it; invalid = false },
            singleLine = true,
            textStyle = TextStyle(color = if (focused) Color.Black else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            cursorBrush = SolidColor(if (focused) Color.Black else Color.White),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.key in OPEN_KEYBOARD_KEYS) true.also { if (event.type == KeyEventType.KeyDown) keyboard?.show() } else false
                }
                .background(if (focused) Color.White else Color.White.copy(alpha = 0.1f))
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag(STEAM_ART_FIELD_TAG),
        )
    }
    if (invalid) Text("Digits only, for example 1145360. 0 disables Steam art and details.", color = Color.White, fontSize = 10.sp)
    ActionRow("Save app id", save)
    ActionRow("Disable Steam art and details", { invalid = false; field.onSave(SteamIdInput.None) })
    ActionRow("Use automatic match", { invalid = false; field.onSave(SteamIdInput.Clear) })
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = OverwatchColors.Muted, fontSize = 11.sp, modifier = Modifier.width(LABEL_WIDTH))
        Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CloseRow(onClick: () -> Unit, modifier: Modifier) = ActionRow("Close", onClick, modifier.testTag(PROPERTIES_CLOSE_TAG))

@Composable
private fun ActionRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (focused) RowFocusText else OverwatchColors.Soft,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) RowFocusFill else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}
