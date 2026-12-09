package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.garulf.overwatch.ui.SwitchThumb
import com.garulf.overwatch.ui.focusedRowStyle
import com.garulf.overwatch.ui.theme.OverwatchColors

private val Divider = Color(0xFF27313C)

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
            .focusedRowStyle(focused)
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
