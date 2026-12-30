package com.garulf.overwatch.next.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class NextShape(val width: Dp, val height: Dp, val corner: Dp, val labelWidth: Dp = width) {
    THUMBNAIL(144.dp, 81.dp, 7.dp),
    LANDSCAPE(200.dp, 112.5.dp, 9.dp),
    WIDE(240.dp, 135.dp, 9.dp),
    BANNER(186.dp, 105.dp, 9.dp),
    POSTER(108.dp, 162.dp, 7.dp),
    SQUARE(108.dp, 108.dp, 7.dp),
    PERSON(80.dp, 80.dp, 40.dp, labelWidth = 160.dp),
}
