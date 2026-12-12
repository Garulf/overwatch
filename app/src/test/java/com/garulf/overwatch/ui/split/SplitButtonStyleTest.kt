package com.garulf.overwatch.ui.split

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitButtonStyleTest {
    @Test
    fun mainSegmentIsBareUntilFocused() {
        assertEquals(Color.Transparent, mainSegmentFill(SplitTone.PLAY, enabled = true, focused = false))
        assertEquals(Color.Transparent, mainSegmentFill(SplitTone.RESUME, enabled = true, focused = false))
    }

    @Test
    fun focusedPlayIsGreenAndEverythingElseIsBlue() {
        assertEquals(Color(0xFF59BF40), mainSegmentFill(SplitTone.PLAY, enabled = true, focused = true))
        assertEquals(Color(0xFF1A9FFF), mainSegmentFill(SplitTone.RESUME, enabled = true, focused = true))
        assertEquals(Color(0xFF1A9FFF), mainSegmentFill(SplitTone.NEUTRAL, enabled = true, focused = true))
    }

    @Test
    fun disabledSegmentIsDarkGreyAndLightensWhenFocused() {
        assertEquals(Color(0xFF23262E), mainSegmentFill(SplitTone.NEUTRAL, enabled = false, focused = false))
        assertEquals(Color(0xFF3D4450), mainSegmentFill(SplitTone.NEUTRAL, enabled = false, focused = true))
    }

    @Test
    fun disabledLabelIsFullWhiteOnlyWhileFocused() {
        assertEquals(Color.White.copy(alpha = 0.5f), mainSegmentContent(enabled = false, focused = false))
        assertEquals(Color.White, mainSegmentContent(enabled = false, focused = true))
        assertEquals(Color.White, mainSegmentContent(enabled = true, focused = false))
    }

    @Test
    fun shineMatchesTheFocusedFill() {
        assertEquals(Color(0xFFBDE5B3), shineColor(SplitTone.PLAY))
        assertEquals(Color(0xFFB3DFFF), shineColor(SplitTone.RESUME))
    }
}
