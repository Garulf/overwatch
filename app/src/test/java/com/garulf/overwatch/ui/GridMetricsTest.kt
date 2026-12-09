package com.garulf.overwatch.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridMetricsTest {
    @Test
    fun postersFillTheWidthWithGapsScaledToThePoster() {
        val grid = gridMetrics(891.dp, 120.dp, 1.5f)
        val rowWidth = grid.itemWidth.value * grid.columns + grid.horizontalGap.value * (grid.columns - 1)
        assertEquals(891f, rowWidth, 0.01f)
        assertEquals(grid.itemWidth.value * 0.2f, grid.horizontalGap.value, 0.01f)
        assertEquals(grid.itemWidth.value * 1.5f * 0.15f, grid.verticalGap.value, 0.01f)
    }

    @Test
    fun widerGapsMeanFewerColumnsThanTheOldSeven() {
        assertEquals(6, gridMetrics(891.dp, 120.dp, 1.5f).columns)
    }

    @Test
    fun alwaysAtLeastOneColumn() {
        assertEquals(1, gridMetrics(50.dp, 120.dp, 1.5f).columns)
    }

    @Test
    fun firstColumnFollowsTheColumnCount() {
        assertTrue(isFirstColumn(0, 5))
        assertTrue(isFirstColumn(5, 5))
        assertFalse(isFirstColumn(6, 5))
        assertTrue(isFirstColumn(6, 6))
    }
}
