package com.garulf.overwatch.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

@Composable
fun OverwatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = OverwatchColors.Accent,
            background = OverwatchColors.Background,
            surface = OverwatchColors.Band,
            onBackground = OverwatchColors.Text,
            onSurface = OverwatchColors.Text,
        ),
        content = content,
    )
}
