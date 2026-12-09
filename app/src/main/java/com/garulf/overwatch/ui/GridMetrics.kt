package com.garulf.overwatch.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

const val GRID_H_GAP_RATIO = 0.2f
const val GRID_V_GAP_RATIO = 0.15f

/** Column count and spacing for a grid whose gaps scale with its items, like Steam's library. */
data class GridMetrics(val columns: Int, val itemWidth: Dp, val horizontalGap: Dp, val verticalGap: Dp)

/**
 * Fits as many columns as [available] holds at about [targetItemWidth], then stretches the
 * items so the rows span it exactly. [itemAspect] is height over width.
 */
fun gridMetrics(available: Dp, targetItemWidth: Dp, itemAspect: Float): GridMetrics {
    val targetGap = targetItemWidth.value * GRID_H_GAP_RATIO
    val columns = floor((available.value + targetGap) / (targetItemWidth.value + targetGap)).toInt().coerceAtLeast(1)
    val itemWidth = available.value / (columns + GRID_H_GAP_RATIO * (columns - 1))
    return GridMetrics(
        columns = columns,
        itemWidth = itemWidth.dp,
        horizontalGap = (itemWidth * GRID_H_GAP_RATIO).dp,
        verticalGap = (itemWidth * itemAspect * GRID_V_GAP_RATIO).dp,
    )
}

/** Whether the item at [index] sits in the grid's first column, where Left opens the side menu. */
fun isFirstColumn(index: Int, columns: Int): Boolean = index % columns == 0
