package com.garulf.overwatch.next.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val INK = 0xFF1B1D25.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val RED = 0xFFD02020.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val CLEAR = 0

class InkedLogoTest {
    @Test
    fun aWhiteLogoTakesTheInk() =
        assertArrayEquals(intArrayOf(INK, INK, CLEAR), inkLogo(intArrayOf(WHITE, WHITE, CLEAR), INK))

    @Test
    fun softEdgesStaySoft() {
        val edge = 0x40FFFFFF
        val inked = inkLogo(intArrayOf(WHITE, edge), INK)!!
        assertEquals(0x40, inked[1] ushr 24)
        assertEquals(INK and 0xFFFFFF, inked[1] and 0xFFFFFF)
    }

    @Test
    fun colourBesideWhiteIsKept() =
        assertArrayEquals(intArrayOf(INK, RED), inkLogo(intArrayOf(WHITE, RED), INK))

    @Test
    fun aLogoWithItsOwnDarkOutlineIsLeftAlone() = assertNull(inkLogo(intArrayOf(WHITE, WHITE, BLACK), INK))

    @Test
    fun aColouredLogoIsLeftAlone() = assertNull(inkLogo(intArrayOf(RED, RED, CLEAR), INK))
}
