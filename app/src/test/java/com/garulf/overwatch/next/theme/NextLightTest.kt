package com.garulf.overwatch.next.theme

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.ui.theme.color
import com.garulf.overwatch.ui.theme.contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextLightTest {
    @Test
    fun wordsReadOnBothPalettes() = listOf(NextDark, NextLight).forEach { tokens ->
        for (paper in listOf(tokens.room, tokens.seat)) {
            assertTrue(contrast(tokens.screen, paper) > 7f)
            assertTrue(contrast(tokens.dim, paper) > 4.5f)
        }
    }

    @Test
    fun everyAccentReadsOnALightPage() = AccentColor.entries.forEach { accent ->
        assertTrue(accent.label, contrast(NextLight.accent(accent.color), NextLight.room) >= 4.5f)
    }

    @Test
    fun aDarkPageKeepsTheAccentAsPicked() = AccentColor.entries.forEach { accent ->
        assertEquals(accent.color, NextDark.accent(accent.color))
    }
}
