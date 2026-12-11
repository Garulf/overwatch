package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.LocalAccent

private val BAR_HEIGHT = 3.dp
private val BAR_INSET = 3.dp
private val BarShape = RoundedCornerShape(BAR_HEIGHT)
private val BarTrack = Color.Black.copy(alpha = 0.7f)

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    if (fraction <= 0f) return
    Box(
        modifier
            .padding(start = BAR_INSET, end = BAR_INSET, bottom = BAR_INSET)
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(BarShape)
            .background(BarTrack),
    ) {
        Box(Modifier.fillMaxWidth(fraction).height(BAR_HEIGHT).background(LocalAccent.current))
    }
}
