package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

/**
 * The typed text lives in plain remembered state, never saved state, so it does not
 * survive a configuration change or process death.
 */
@Composable
internal fun TextEntryPanel(
    title: String,
    initial: String,
    hint: String?,
    error: String?,
    secret: Boolean = false,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val fieldFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) {
        withFrameNanos {}
        fieldFocus.requestFocusIfAttached()
    }

    InfoRow(title)
    EntryField(
        text = text,
        onTextChange = { text = it },
        secret = secret,
        onDone = { focusManager.moveFocus(FocusDirection.Down) },
        modifier = Modifier.focusRequester(fieldFocus),
    )
    if (hint != null) InfoRow(hint)
    if (error != null) InfoRow(error)
    SettingRow(title = "Save", onClick = { onSubmit(text) })
}

@Composable
private fun EntryField(text: String, onTextChange: (String) -> Unit, secret: Boolean, onDone: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val done = {
        keyboard?.hide()
        onDone()
    }
    val shape = RoundedCornerShape(4.dp)
    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        singleLine = true,
        textStyle = TextStyle(color = OverwatchColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(OverwatchColors.Accent),
        keyboardOptions = if (secret) {
            KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done)
        } else {
            KeyboardOptions(imeAction = ImeAction.Done)
        },
        keyboardActions = KeyboardActions(onDone = { done() }),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isKeyDown = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionCenter -> true.also { if (isKeyDown) keyboard?.show() }
                    Key.DirectionDown -> true.also { if (isKeyDown) done() }
                    else -> false
                }
            }
            .background(OverwatchColors.QuickAccessPanel, shape)
            .border(1.dp, if (focused) OverwatchColors.Accent else OverwatchColors.Pill, shape),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) { inner() }
        },
    )
}
