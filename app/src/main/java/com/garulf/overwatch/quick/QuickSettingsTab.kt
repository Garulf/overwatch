package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

private val rowShape = RoundedCornerShape(2.dp)
private val FocusedRow = Color(0xFF3A4654)
private val Divider = Color(0xFF27313C)
private val SwitchOff = Color(0xFF9AA4AE)

@Composable
internal fun QuickSettingsTab(
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
) {
    QuickRow("Wi-Fi", onClick = { onLaunch(SettingsIntents.wifi()) })
    QuickRow("Display", onClick = { onLaunch(SettingsIntents.display()) })
    QuickRow("Sound", onClick = { onLaunch(SettingsIntents.sound()) })
    QuickRow("All settings", onClick = { onLaunch(SettingsIntents.all()) })
    QuickRow("Low effects", onClick = { onLowEffects(!lowEffects) }) { SwitchThumb(lowEffects) }
}

@Composable
internal fun QuickRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) FocusedRow else Color.Transparent, rowShape)
            .border(1.dp, if (focused) Color.White.copy(alpha = 0.35f) else Color.Transparent, rowShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = OverwatchColors.Text, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        trailing()
    }
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(Divider))
}

@Composable
private fun SwitchThumb(on: Boolean) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 15.dp)
            .background(if (on) OverwatchColors.Accent else OverwatchColors.Deep, CircleShape)
            .padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(11.dp).background(if (on) Color.White else SwitchOff, CircleShape))
    }
}
