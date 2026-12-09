package com.garulf.overwatch.ui

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusOutlineTest {
    @Test
    fun strokeInnerEdgeSitsTheOutsetAwayFromTheItem() {
        val ring = outlineRect(Size(100f, 60f), outset = 4f, strokeWidth = 3f)
        val strokeHalf = 1.5f

        assertEquals(-4f, ring.left + strokeHalf, 0.001f)
        assertEquals(-4f, ring.top + strokeHalf, 0.001f)
        assertEquals(104f, ring.right - strokeHalf, 0.001f)
        assertEquals(64f, ring.bottom - strokeHalf, 0.001f)
    }
}
