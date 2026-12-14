package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.LauncherDialog
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.modal.RegisterModal

private val MenuFooterHints = listOf(FooterHint.back("Cancel"))

@Composable
fun AppActionsMenu(
    app: LaunchableApp,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit,
) {
    fun act(action: () -> Unit) = {
        action()
        onDismiss()
    }

    RegisterModal()
    LauncherDialog(onDismissRequest = onDismiss) {
        ModalSound()
        FooterScreenHints(MenuFooterHints, FooterLevel.Modal)
        val firstItem = remember { FocusRequester() }
        LaunchedEffect(Unit) { firstItem.requestFocus() }
        Column(
            modifier = Modifier
                .uiSoundKeys()
                .width(220.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(12.dp),
        ) {
            Text(
                text = app.label,
                color = OverwatchColors.Muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp, bottom = 8.dp),
            )
            MenuRow(if (pinned) "Unpin" else "Pin to Home", act(onTogglePin), Modifier.focusRequester(firstItem))
            if (pinned && canMoveLeft) MenuRow("Move left", act(onMoveLeft))
            if (pinned && canMoveRight) MenuRow("Move right", act(onMoveRight))
            MenuRow("Hide", act(onHide))
        }
    }
}

@Composable
private fun MenuRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = label,
        color = if (focused) OverwatchColors.Background else OverwatchColors.Soft,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .fillMaxWidth()
            .background(if (focused) OverwatchColors.Text else OverwatchColors.QuickAccessPanel, RoundedCornerShape(5.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}
