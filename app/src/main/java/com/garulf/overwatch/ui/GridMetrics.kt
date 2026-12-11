package com.garulf.overwatch.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

val LIBRARY_EDGE = 33.dp
val LIBRARY_CAPSULE_WIDTH = 129.dp
val GRID_MIN_COLUMN_GAP = 12.dp
val GRID_ROW_GAP = 31.5.dp

data class GridMetrics(val columns: Int, val itemWidth: Dp, val horizontalGap: Dp, val verticalGap: Dp)

/**
 * Steam's library grid: items keep [itemWidth], as many columns as fit with at least
 * [GRID_MIN_COLUMN_GAP] between them, and the spare width is spread across the gaps.
 */
fun gridMetrics(available: Dp, itemWidth: Dp): GridMetrics {
    val columns = floor((available.value + GRID_MIN_COLUMN_GAP.value) / (itemWidth.value + GRID_MIN_COLUMN_GAP.value))
        .toInt()
        .coerceAtLeast(1)
    val spare = available.value - columns * itemWidth.value
    val gap = if (columns > 1) spare / (columns - 1) else 0f
    return GridMetrics(columns, itemWidth, gap.coerceAtLeast(0f).dp, GRID_ROW_GAP)
}

/** Whether the item at [index] sits in the grid's first column, where Left opens the side menu. */
fun isFirstColumn(index: Int, columns: Int): Boolean = index % columns == 0
