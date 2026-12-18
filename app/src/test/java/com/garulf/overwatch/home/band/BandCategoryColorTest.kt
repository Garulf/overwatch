package com.garulf.overwatch.home.band

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

class BandCategoryColorTest {
    @Test
    fun liveCategoriesAreGreen() {
        assertEquals(categoryColor("WATCHING NOW"), categoryColor("PLAYING NOW"))
        assertEquals(0xFF59BF40.toInt(), categoryColor("PLAYING NOW").toArgb())
        assertEquals(0xFF1A9FFF.toInt(), categoryColor("NEW VIDEO").toArgb())
    }

    @Test
    fun pausedIsOnlineBlueAndLastHereIsOfflineGrey() {
        assertEquals(0xFF4CB4FF.toInt(), categoryColor("PAUSED").toArgb())
        assertEquals(0xFF8B929A.toInt(), categoryColor("LAST HERE").toArgb())
    }
}
