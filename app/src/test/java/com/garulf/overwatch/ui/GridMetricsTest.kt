package com.garulf.overwatch.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridMetricsTest {
    @Test
    fun capsulesKeepTheirWidthAndSpreadTheSpareWidthAsGaps() {
        val grid = gridMetrics(894.dp, 129.dp)
        assertEquals(6, grid.columns)
        assertEquals(129f, grid.itemWidth.value, 0.001f)
        assertEquals(24f, grid.horizontalGap.value, 0.001f)
        assertEquals(31.5f, grid.verticalGap.value, 0.001f)
        val rowWidth = grid.itemWidth.value * grid.columns + grid.horizontalGap.value * (grid.columns - 1)
        assertEquals(894f, rowWidth, 0.01f)
    }

    @Test
    fun aColumnNeedsRoomForTheMinimumGap() {
        assertEquals(5, gridMetrics(129.dp * 6 + 12.dp * 5 - 1.dp, 129.dp).columns)
        assertEquals(6, gridMetrics(129.dp * 6 + 12.dp * 5, 129.dp).columns)
    }

    @Test
    fun alwaysAtLeastOneColumn() {
        val grid = gridMetrics(50.dp, 120.dp)
        assertEquals(1, grid.columns)
        assertEquals(0f, grid.horizontalGap.value, 0.001f)
    }

    @Test
    fun firstColumnFollowsTheColumnCount() {
        assertTrue(isFirstColumn(0, 5))
        assertTrue(isFirstColumn(5, 5))
        assertFalse(isFirstColumn(6, 5))
        assertTrue(isFirstColumn(6, 6))
    }
}
