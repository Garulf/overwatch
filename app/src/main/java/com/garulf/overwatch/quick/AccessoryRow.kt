package com.garulf.overwatch.quick

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.ConnectedAccessory
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.ui.BatteryGauge
import com.garulf.overwatch.ui.BatteryPlacement
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk

@Composable
internal fun AccessoryRow(device: ConnectedAccessory, locked: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val tint = if (device.active) LocalAccent.current else LocalInk.current.text
    QuickRowFrame(
        separator = !focused,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .quickRowFocus(focused)
            .semantics { if (locked) stateDescription = OWNER_ONLY_STATE }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Image(
            imageVector = remember(device.kind) { accessoryIcon(device.kind) },
            contentDescription = device.kind.label,
            modifier = Modifier.size(18.dp),
            colorFilter = ColorFilter.tint(tint),
        )
        Text(
            device.name,
            modifier = Modifier.weight(1f).padding(start = 4.5.dp, end = 6.dp),
            fontSize = QuickRowText,
            lineHeight = 15.sp,
            color = LocalInk.current.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (device.active) {
            Text("Active", color = tint, fontSize = 10.5.sp, modifier = Modifier.padding(end = 6.dp))
        }
        device.batteryPercent?.let { level ->
            Text("$level%", color = LocalInk.current.text, fontSize = QuickRowText, lineHeight = 15.sp)
            BatteryGauge(
                level,
                BatteryPlacement.ACCESSORY,
                Modifier.padding(start = 4.dp).size(21.dp, 12.dp),
                outline = LocalInk.current.text,
            )
        }
    }
}

private fun accessoryIcon(kind: AccessoryKind): ImageVector {
    val path = when (kind) {
        AccessoryKind.REMOTE -> "M9 2h6q2 0 2 2v16q0 2-2 2H9q-2 0-2-2V4q0-2 2-2ZM10 8a2 2 0 1 0 4 0a2 2 0 1 0-4 0M10 14h.1M14 14h.1M11 18h2"
        AccessoryKind.CONTROLLER -> "M8 6h8q4 0 5 5l1 6q-1 5-6-1H8q-5 6-6 1l1-6q1-5 5-5ZM6 11h4M8 9v4M15 12h.1M18 10h.1"
        AccessoryKind.HEADPHONES -> "M3 15v-3a9 9 0 0 1 18 0v3M3 13h4v8H5q-2 0-2-2ZM21 13h-4v8h2q2 0 2-2Z"
        AccessoryKind.SPEAKER -> "M5 3h14v18H5ZM12 7h.1M8.5 14a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0"
        AccessoryKind.KEYBOARD -> "M2 5h20v14H2ZM6 9h.1M10 9h.1M14 9h.1M18 9h.1M6 12h.1M10 12h.1M14 12h.1M18 12h.1M8 15h8"
        AccessoryKind.MOUSE -> "M5 9a7 7 0 0 1 14 0v6a7 7 0 0 1-14 0ZM12 6v4"
        AccessoryKind.OTHER -> "M5 6l13 12-6 4V2l6 4L5 18"
    }
    return ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply { stroke(path, Color.White, width = 2f) }.build()
}
