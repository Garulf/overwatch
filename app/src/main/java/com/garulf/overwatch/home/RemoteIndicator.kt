package com.garulf.overwatch.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.BatteryGauge
import com.garulf.overwatch.ui.BatteryPlacement
import com.garulf.overwatch.ui.theme.OverwatchColors

internal fun RemoteStatus.description(): String = when {
    !connected -> "Remote disconnected"
    batteryPercent == null -> "Remote connected"
    else -> "Remote connected, battery $batteryPercent%"
}

@Composable
internal fun RemoteIndicator(status: RemoteStatus, focused: Boolean) {
    val battery = status.batteryPercent.takeIf { status.connected }
    val description = status.description()
    val ink = when {
        focused -> Color.Black
        status.connected -> Color.White
        else -> OverwatchColors.Muted
    }
    val cutout = if (focused) Color.White else OverwatchColors.Deep
    Box(Modifier.size(16.5.dp, 18.dp).semantics { contentDescription = description }) {
        Canvas(Modifier.matchParentSize()) {
            scale(size.height / 24f, pivot = Offset.Zero) {
                val x = if (battery == null) 11f else 5f
                drawRoundRect(ink, Offset(x - 5f, 1f), Size(10f, 22f), CornerRadius(4f))
                drawCircle(cutout, 3.3f, Offset(x, 7f))
                drawCircle(ink, 1.35f, Offset(x, 7f))
                for (button in listOf(x - 1.8f, x + 1.8f)) {
                    drawCircle(cutout, 1.05f, Offset(button, 13.5f))
                }
                drawLine(cutout, Offset(x - 1.6f, 17.5f), Offset(x + 1.6f, 17.5f), 1.6f, StrokeCap.Round)
                if (!status.connected) {
                    drawLine(cutout, Offset(2f, 3f), Offset(20f, 21f), 5f, StrokeCap.Round)
                    drawLine(if (focused) Color.Black else Color.White, Offset(2f, 3f), Offset(20f, 21f), 2.3f, StrokeCap.Round)
                }
            }
        }
        if (battery != null) {
            BatteryGauge(battery, BatteryPlacement.HEADER, Modifier.align(Alignment.CenterEnd).size(7.5.dp, 15.dp), ink)
        }
    }
}
