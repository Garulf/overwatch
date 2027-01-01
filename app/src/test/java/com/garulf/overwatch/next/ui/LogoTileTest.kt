package com.garulf.overwatch.next.ui

import android.graphics.Rect
import com.garulf.overwatch.next.theme.NextDark
import com.garulf.overwatch.next.theme.NextLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val RED = 0xFFD02020.toInt()
private const val CLEAR = 0

@RunWith(RobolectricTestRunner::class)
class LogoTileTest {
    @Test
    fun aWhiteLogoGetsTheDarkPlate() = assertEquals(NextDark.room, plateFor(intArrayOf(WHITE, CLEAR, WHITE)))

    @Test
    fun aBlackLogoGetsTheLightPlate() = assertEquals(NextLight.room, plateFor(intArrayOf(BLACK, CLEAR, BLACK)))

    @Test
    fun aColouredLogoGetsTheDarkPlate() = assertEquals(NextDark.room, plateFor(intArrayOf(RED, RED, RED)))

    @Test
    fun blackDetailsInAWhiteLogoDoNotTurnThePlateLight() =
        assertEquals(NextDark.room, plateFor(intArrayOf(WHITE, WHITE, WHITE, BLACK)))

    @Test
    fun emptyMarginsAreLeftOut() {
        val picture = intArrayOf(
            CLEAR, CLEAR, CLEAR, CLEAR,
            CLEAR, WHITE, RED, CLEAR,
            CLEAR, CLEAR, CLEAR, CLEAR,
        )
        assertEquals(Rect(1, 1, 3, 2), drawnPart(picture, width = 4))
        assertNull(drawnPart(intArrayOf(CLEAR, CLEAR), width = 2))
    }
}
