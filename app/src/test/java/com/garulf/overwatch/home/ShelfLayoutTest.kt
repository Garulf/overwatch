package com.garulf.overwatch.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfLayoutTest {
    private val layout = ShelfLayout(height = 210.dp, gap = 10.dp, dividerGap = 14.dp)

    private fun assertDp(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 0.01f)

    @Test
    fun onlyTheFirstItemIsTheHero() {
        assertTrue(layout.isHero(0))
        assertFalse(layout.isHero(1))
        assertFalse(layout.isHero(7))
    }

    @Test
    fun heroIsLandscapeAndPortraitsAreTwoByThreeAtTheRowHeight() {
        assertDp(449.4.dp, layout.width(0))
        assertDp(140.dp, layout.width(1))
        assertDp(140.dp, layout.width(5))
    }

    @Test
    fun dividerGapSeparatesTheHeroFromThePortraits() {
        assertDp(0.dp, layout.x(0))
        assertDp(449.4.dp + 29.dp, layout.x(1))
        assertDp(449.4.dp + 29.dp + 150.dp * 2, layout.x(3))
    }

    @Test
    fun rowStaysPutForTheHeroAndFirstPortrait() {
        assertDp(0.dp, layout.scroll(0))
        assertDp(0.dp, layout.scroll(1))
    }

    @Test
    fun laterPortraitsSlideIntoTheFirstPortraitSlot() {
        assertDp(150.dp, layout.scroll(2))
        assertDp(450.dp, layout.scroll(4))
        for (index in 1..6) assertDp(layout.x(1), layout.selectedX(index))
        assertDp(0.dp, layout.selectedX(0))
    }
}
