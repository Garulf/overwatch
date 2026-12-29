package com.garulf.overwatch.next.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.LocalAccent

@Composable
internal fun NextMark(modifier: Modifier = Modifier, color: Color = LocalAccent.current) {
    Spacer(
        modifier.size(26.dp).drawBehind {
            val stroke = size.minDimension * 0.17f
            drawCircle(color, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        },
    )
}
