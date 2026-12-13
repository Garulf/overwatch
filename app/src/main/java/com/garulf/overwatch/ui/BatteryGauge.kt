package com.garulf.overwatch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.garulf.overwatch.ui.theme.OverwatchColors

// Steam's controller header uses a tighter alert threshold than the accessory list.
internal enum class BatteryPlacement(val criticalPercent: Int) { HEADER(10), ACCESSORY(20) }

internal fun batteryFill(percent: Int, placement: BatteryPlacement) =
    if (percent <= placement.criticalPercent) Color(0xFFE01D79) else OverwatchColors.Green

@Composable
internal fun BatteryGauge(
    percent: Int,
    placement: BatteryPlacement,
    modifier: Modifier,
    outline: Color = Color.White,
) {
    val fill = batteryFill(percent, placement)
    Canvas(modifier) {
        val vertical = placement == BatteryPlacement.HEADER
        val unit = if (vertical) minOf(size.height / 42, size.width / 24) else minOf(size.width / 42, size.height / 24)
        withTransform({
            translate(center.x, center.y)
            if (vertical) rotate(-90f, Offset.Zero)
            scale(unit, unit, Offset.Zero)
            translate(-21f, -12f)
        }) {
            drawRect(outline, Offset(1.5f, 1.5f), Size(36f, 21f), style = Stroke(3f))
            drawRect(outline, Offset(39f, 8f), Size(3f, 8f))
            drawRect(fill, Offset(6f, 6f), Size(27f * percent.coerceIn(0, 100) / 100, 12f))
        }
    }
}
