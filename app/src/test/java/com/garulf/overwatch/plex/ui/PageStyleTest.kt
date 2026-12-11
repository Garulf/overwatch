package com.garulf.overwatch.plex.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PageStyleTest {
    @Test
    fun playIsGreenAndResumeIsBlue() {
        assertEquals(Color(0xFF59BF40), primaryButtonColor(resuming = false))
        assertEquals(Color(0xFF1A9FFF), primaryButtonColor(resuming = true))
    }
}
