package com.garulf.overwatch.quick

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun NotificationsTab() {
    Text(
        "No new notifications",
        color = OverwatchColors.MenuIdle,
        fontSize = QuickRowText,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
    )
}
