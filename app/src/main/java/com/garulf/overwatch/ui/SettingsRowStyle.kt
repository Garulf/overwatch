package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

val FocusedFill = Color(0xFF3A4654)
private val SwitchOff = Color(0xFF9AA4AE)
private val RowShape = RoundedCornerShape(2.dp)

fun Modifier.focusedRowStyle(focused: Boolean): Modifier = this
    .background(if (focused) FocusedFill else Color.Transparent, RowShape)
    .border(1.dp, if (focused) Color.White.copy(alpha = 0.35f) else Color.Transparent, RowShape)

@Composable
fun SwitchThumb(on: Boolean, offTrack: Color = OverwatchColors.Deep) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 15.dp)
            .background(if (on) LocalAccent.current else offTrack, CircleShape)
            .padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(11.dp).background(if (on) Color.White else SwitchOff, CircleShape))
    }
}
