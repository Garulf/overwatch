package com.garulf.overwatch.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfLayoutTest {
    private val layout = ShelfLayout(960.dp, 540.dp, portraits = true)
    private val wide = ShelfLayout(960.dp, 540.dp)

    private fun assertDp(expected: Dp, actual: Dp) = assertEquals(expected.value, actual.value, 0.01f)

    @Test
    fun wideScreenUsesTheBigPictureFeaturedAspectAndPortraitDimensions() {
        assertTrue(layout.isHero(0))
        assertFalse(layout.isHero(1))
        assertDp(414.dp, layout.width(0))
        assertDp(129.dp, layout.width(1))
        assertDp(193.5.dp, layout.height)
        assertDp(26.88.dp, layout.inset)
    }

    @Test
    fun portraitBreakpointsFollowViewportWidthAndShortScreenOverride() {
        assertDp(82.5.dp, ShelfLayout(639.75.dp, 540.dp).portraitWidth)
        assertDp(100.5.dp, ShelfLayout(640.dp, 540.dp).portraitWidth)
        assertDp(100.5.dp, ShelfLayout(959.dp, 540.dp).portraitWidth)
        assertDp(82.5.dp, ShelfLayout(960.dp, 375.dp).portraitWidth)
        assertDp(129.dp, ShelfLayout(960.dp, 376.dp).portraitWidth)
    }

    @Test
    fun dividerAndGapsAreIncludedInScrollGeometry() {
        assertDp(0.dp, layout.x(0))
        assertDp(439.5.dp, layout.x(1))
        assertDp(715.5.dp, layout.x(3))
        assertDp(172.5.dp, layout.dividerHeight)
    }

    @Test
    fun shortRowsAndTheFirstItemStayAtTheLeadingEdge() {
        assertDp(0.dp, layout.scroll(0, 0))
        assertDp(0.dp, layout.scroll(0, 8))
        assertDp(0.dp, layout.scroll(2, 3))
        assertDp(layout.inset, layout.selectedX(0, 8))
    }

    @Test
    fun selectionCentersUntilTheLastCoverReachesTheEndInset() {
        for (index in 1..4) assertDp(480.dp, layout.selectedX(index, 8) + layout.portraitWidth / 2)
        assertDp(960.dp - layout.inset, layout.selectedX(7, 8) + layout.portraitWidth)
        assertDp(layout.scroll(6, 8), layout.scroll(7, 8))
    }

    @Test
    fun wideShelfMakesEveryTileHeroSizedWideArt() {
        assertTrue((0..5).all(wide::isWide))
        assertTrue(wide.isHero(0))
        assertFalse(wide.isHero(1))
        assertDp(414.dp, wide.width(1))
        assertDp(439.5.dp + 414.dp + 9.dp, wide.x(2))
    }

    @Test
    fun portraitShelfKeepsCoversAfterTheHero() {
        assertTrue(layout.isWide(0))
        assertFalse(layout.isWide(1))
    }

    @Test
    fun wideShelfCentresTheSelectionUntilTheLastTileReachesTheEndInset() {
        assertDp(480.dp, wide.selectedX(2, 8) + wide.width(2) / 2)
        assertDp(960.dp - wide.inset, wide.selectedX(7, 8) + wide.width(7))
        assertDp(0.dp, wide.scroll(0, 8))
    }
}
