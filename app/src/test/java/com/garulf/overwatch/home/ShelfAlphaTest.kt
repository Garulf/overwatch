package com.garulf.overwatch.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfAlphaTest {
    @Test
    fun shelfIsOpaqueBeforeTheSlide() {
        assertEquals(1f, shelfAlpha(0f), 0.001f)
    }

    @Test
    fun shelfFadesOverTheFirstHalfOfTheSlide() {
        assertEquals(0.5f, shelfAlpha(0.25f), 0.001f)
        assertEquals(0f, shelfAlpha(0.5f), 0.001f)
    }

    @Test
    fun shelfStaysHiddenOnceSlid() {
        assertEquals(0f, shelfAlpha(1f), 0.001f)
    }
}
