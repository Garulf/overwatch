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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.modal.RowFocusFill
import com.garulf.overwatch.ui.modal.RowFocusText
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val PanelFill = Color(0xFF1F252C)
private val LABEL_WIDTH = 150.dp

const val PROPERTIES_CLOSE_TAG = "properties-close"

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PropertiesPanel(rows: List<Pair<String, String>>, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { closeFocus.requestFocusIfAttached() }
    BackHandler(onBack = onClose)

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
            CloseRow(onClose, Modifier.padding(top = 10.dp).focusRequester(closeFocus))
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = OverwatchColors.Muted, fontSize = 11.sp, modifier = Modifier.width(LABEL_WIDTH))
        Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CloseRow(onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Text(
        "Close",
        color = if (focused) RowFocusText else OverwatchColors.Soft,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) RowFocusFill else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
            .testTag(PROPERTIES_CLOSE_TAG),
    )
}
