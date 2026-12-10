package com.garulf.overwatch.ui.theme

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.profile.AccentColor
import org.junit.Assert.assertEquals
import org.junit.Test

class AccentTest {
    @Test
    fun accentColorsPinned() {
        assertEquals(Color(0xFF1A9FFF), AccentColor.BLUE.color)
        assertEquals(Color(0xFFFF8A3D), AccentColor.ORANGE.color)
        assertEquals(Color(0xFF59BF40), AccentColor.GREEN.color)
        assertEquals(Color(0xFFC86BFF), AccentColor.PURPLE.color)
        assertEquals(Color(0xFFFF5C7A), AccentColor.PINK.color)
        assertEquals(Color(0xFFE8C547), AccentColor.YELLOW.color)
        assertEquals(OverwatchColors.Accent, AccentColor.BLUE.color)
    }
}
