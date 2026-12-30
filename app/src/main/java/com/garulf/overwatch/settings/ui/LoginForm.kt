package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalInk

private val LabelWidth = 90.dp

/** Keeps the whole form on screen, as focusing a field only scrolls to that field. */
@Composable
internal fun LoginForm(error: String?, content: @Composable (first: FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    val whole = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        first.requestFocusIfAttached()
    }
    LaunchedEffect(error) {
        repeat(2) { withFrameNanos {} }
        whole.bringIntoView()
    }
    Column(Modifier.bringIntoViewRequester(whole)) { content(first) }
}

@Composable
internal fun LoginField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    Row(Modifier.padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = LocalInk.current.label,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            modifier = Modifier.settingsFieldSpacing().width(LabelWidth),
        )
        EntryField(
            text = text,
            onTextChange = onTextChange,
            secret = secret,
            onDone = { focusManager.moveFocus(FocusDirection.Down) },
            modifier = modifier.weight(1f).semantics { contentDescription = label },
        )
    }
}
