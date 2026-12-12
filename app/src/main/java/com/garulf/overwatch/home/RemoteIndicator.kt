package com.garulf.overwatch.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun RemoteIndicator(status: RemoteStatus, modifier: Modifier) {
    val battery = status.batteryPercent
    val description = when {
        !status.connected -> "Remote disconnected"
        battery == null -> "Remote connected"
        else -> "Remote connected, battery $battery%"
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val ink = if (status.connected) Color.White else OverwatchColors.Muted
            val x = if (battery == null) 12f else 7f
            drawRoundRect(ink, Offset(x - 5f, 1f), Size(10f, 22f), CornerRadius(4f))
            drawCircle(OverwatchColors.Deep, 3.3f, Offset(x, 7f))
            drawCircle(ink, 1.35f, Offset(x, 7f))
            for (button in listOf(x - 1.8f, x + 1.8f)) {
                drawCircle(OverwatchColors.Deep, 1.05f, Offset(button, 13.5f))
            }
            drawLine(OverwatchColors.Deep, Offset(x - 1.6f, 17.5f), Offset(x + 1.6f, 17.5f), 1.6f, StrokeCap.Round)
            if (!status.connected) {
                drawLine(OverwatchColors.Deep, Offset(3f, 3f), Offset(21f, 21f), 5f, StrokeCap.Round)
                drawLine(Color.White, Offset(3f, 3f), Offset(21f, 21f), 2.3f, StrokeCap.Round)
            } else if (battery != null) {
                val color = if (battery <= 15) Color(0xFFFF635B) else Color.White
                drawRect(color, Offset(17f, 6f), Size(3f, 2f))
                drawRoundRect(color, Offset(15f, 8f), Size(7f, 14f), CornerRadius(1f), style = Stroke(1.5f))
                val fill = 10.5f * battery / 100f
                drawRect(color, Offset(16.75f, 20.25f - fill), Size(3.5f, fill))
            }
        }
    }
}
