package com.garulf.overwatch.plex.ui

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.pillColors
import com.garulf.overwatch.ui.theme.OverwatchColors
import org.junit.Assert.assertEquals
import org.junit.Test

class PageStyleTest {
    @Test
    fun playIsGreenAndResumeIsBlue() {
        assertEquals(Color(0xFF59BF40), primaryButtonColor(resuming = false))
        assertEquals(Color(0xFF1A9FFF), primaryButtonColor(resuming = true))
    }

    @Test
    fun selectedPillIsDarkGreyAndFocusedIsLight() {
        assertEquals(OverwatchColors.Segment, pillColors(selected = true, focused = false).first)
        assertEquals(Color.Transparent, pillColors(selected = false, focused = false).first)
        assertEquals(OverwatchColors.Soft, pillColors(selected = true, focused = true).first)
    }
}
