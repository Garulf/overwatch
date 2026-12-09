package com.garulf.overwatch.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
fun ComingLater(title: String, message: String, onOpenMenu: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val opensMenu = onOpenMenu != null && event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onOpenMenu()
                opensMenu
            }
            .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(text = title, color = OverwatchColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(text = message, color = OverwatchColors.Muted, fontSize = 12.sp)
    }
}
