package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.modal.RegisterModal

private val EditHint = FooterHint.ok("Edit")

/**
 * The typed text lives in plain remembered state, never saved state, so it does not
 * survive a configuration change or process death. A [secret] entry opens as a dialog
 * over the pane; anything else expands inline below its row.
 */
@Composable
internal fun TextEntryPanel(
    title: String,
    initial: String,
    hint: String?,
    error: String?,
    secret: Boolean = false,
    submitLabel: String = "Save",
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
) {
    if (secret) {
        SecretEntryDialog(title, initial, hint, error, submitLabel, onSubmit, onClose)
    } else {
        InlineTextEntry(title, initial, hint, error, submitLabel, onSubmit, onClose)
    }
}

@Composable
private fun InlineTextEntry(
    title: String,
    initial: String,
    hint: String?,
    error: String?,
    submitLabel: String,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val fieldFocus = rememberFocusOnOpen()
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onClose)
    RegisterModal()

    InfoRow(title)
    EntryField(
        text = text,
        onTextChange = { text = it },
        secret = false,
        onDone = { focusManager.moveFocus(FocusDirection.Down) },
        modifier = Modifier.focusRequester(fieldFocus),
    )
    if (hint != null) InfoRow(hint)
    if (error != null) InfoRow(error)
    SettingRow(title = submitLabel, onClick = { onSubmit(text) })
}

@Composable
private fun SecretEntryDialog(
    title: String,
    initial: String,
    hint: String?,
    error: String?,
    submitLabel: String,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    SettingsDialogFrame(title, onDismiss = onClose) {
        val fieldFocus = rememberFocusOnOpen()
        val submitFocus = remember { FocusRequester() }
        if (hint != null) DialogText(hint)
        EntryField(
            text = text,
            onTextChange = { text = it },
            secret = true,
            onDone = { submitFocus.requestFocusIfAttached() },
            modifier = Modifier.focusRequester(fieldFocus),
        )
        if (error != null) {
            Spacer(Modifier.height(DialogErrorGap))
            DialogText(error, last = true)
        }
        DialogButtonRow {
            DialogButton(submitLabel, { onSubmit(text) }, Modifier.focusRequester(submitFocus), DialogRole.PRIMARY)
            DialogButton("Cancel", onClose)
        }
    }
}

@Composable
private fun rememberFocusOnOpen(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        requester.requestFocusIfAttached()
    }
    return requester
}

@Composable
private fun EntryField(text: String, onTextChange: (String) -> Unit, secret: Boolean, onDone: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val done = {
        keyboard?.hide()
        onDone()
    }
    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        singleLine = true,
        textStyle = fieldTextStyle(focused),
        cursorBrush = fieldCursor(focused),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) {
            KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done)
        } else {
            KeyboardOptions(imeAction = ImeAction.Done)
        },
        keyboardActions = KeyboardActions(onDone = { done() }),
        modifier = modifier
            .settingsFieldSpacing()
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .footerHints(EditHint)
            .onPreviewKeyEvent { event ->
                val isKeyDown = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionCenter -> true.also { if (isKeyDown) keyboard?.show() }
                    Key.DirectionDown -> true.also { if (isKeyDown) done() }
                    else -> false
                }
            }
            .settingsFieldFill(focused),
        decorationBox = { inner -> FieldDecoration(placeholder = null, empty = text.isEmpty(), inner = inner) },
    )
}

private val FieldGap = 4.5.dp
private val DialogErrorGap = 7.5.dp
private val FieldFill = Color.White.copy(alpha = 0.1f)
private val FieldPlaceholder = Color(0xFF67707B)

internal fun fieldTextStyle(focused: Boolean) =
    TextStyle(color = if (focused) Color.Black else OverwatchColors.MenuIcon, fontSize = 12.sp, lineHeight = 15.sp)

internal fun fieldCursor(focused: Boolean) = SolidColor(if (focused) Color.Black else Color.White)

internal fun Modifier.settingsFieldSpacing(): Modifier = padding(top = FieldGap)

internal fun Modifier.settingsFieldFill(focused: Boolean): Modifier = background(if (focused) Color.White else FieldFill)

@Composable
internal fun FieldDecoration(placeholder: String?, empty: Boolean, inner: @Composable () -> Unit) {
    Box(Modifier.padding(horizontal = 12.dp, vertical = 7.5.dp)) {
        if (empty && placeholder != null) {
            Text(placeholder, color = FieldPlaceholder, fontSize = 12.sp, lineHeight = 15.sp, fontStyle = FontStyle.Italic)
        }
        inner()
    }
}
