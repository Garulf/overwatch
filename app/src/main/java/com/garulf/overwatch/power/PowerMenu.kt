package com.garulf.overwatch.power

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SLEEP_SETUP_MESSAGE = "Sleep needs a one-time setup over ADB."

@Composable
fun PowerMenu(controller: PowerController, onClose: () -> Unit) {
    val firstButton = remember { FocusRequester() }
    var setupNeeded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { firstButton.requestFocusIfAttached() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .width(240.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Power", color = OverwatchColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (setupNeeded) Text(SLEEP_SETUP_MESSAGE, color = OverwatchColors.Muted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PowerButton(
                    "Sleep",
                    onClick = {
                        when (controller.sleep()) {
                            SleepResult.Locked -> onClose()
                            SleepResult.NeedsSetup -> setupNeeded = true
                        }
                    },
                    modifier = Modifier.focusRequester(firstButton),
                )
                PowerButton("Cancel", onClose)
            }
        }
    }
}

@Composable
private fun PowerButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
