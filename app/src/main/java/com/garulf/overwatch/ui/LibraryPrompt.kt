package com.garulf.overwatch.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.icon
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun LibraryPrompt(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxSize().padding(horizontal = LIBRARY_EDGE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            icon, contentDescription = null,
            colorFilter = ColorFilter.tint(OverwatchColors.Text),
            modifier = Modifier.size(54.dp).background(LocalAccent.current.copy(alpha = 0.22f), CircleShape).padding(13.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(title, color = OverwatchColors.Text, fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Text(
            message, color = OverwatchColors.MenuIdle, fontSize = 13.sp, lineHeight = 18.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp).widthIn(max = 420.dp),
        )
        action()
    }
}

@Composable
internal fun LibrarySetup(
    section: MenuItem,
    message: String,
    actionLabel: String,
    actionTag: String,
    onAction: () -> Unit,
    onOpenMenu: () -> Unit,
    actionModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    actionFocus: FocusRequester? = null,
) {
    val focus = actionFocus ?: remember { FocusRequester() }
    if (actionFocus == null) {
        LaunchedEffect(Unit) {
            withFrameNanos {}
            focus.requestFocusIfAttached()
        }
    }
    LibraryPrompt(section.icon, section.label, message, modifier) {
        var focused by remember { mutableStateOf(false) }
        Spacer(Modifier.height(20.dp))
        Text(
            actionLabel,
            color = if (focused) OverwatchColors.Deep else OverwatchColors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = actionModifier
                .testTag(actionTag)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .footerHints(FooterHint.ok(actionLabel))
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Pill, CircleShape)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onAction)
                .padding(horizontal = 22.dp, vertical = 9.dp),
        )
    }
}
