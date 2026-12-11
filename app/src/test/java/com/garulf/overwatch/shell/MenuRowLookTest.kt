package com.garulf.overwatch.shell

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.theme.OverwatchColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuRowLookTest {
    @Test
    fun currentPageKeepsTheBarAndRaiseWithoutFocus() {
        val look = menuRowLook(focused = false, current = true)
        assertTrue(look.bar)
        assertTrue(look.raised)
        assertEquals(Color.White, look.content)
        assertEquals(Color.Transparent, look.settle)
    }

    @Test
    fun focusRaisesAndFillsWithoutTheBar() {
        val look = menuRowLook(focused = true, current = false)
        assertFalse(look.bar)
        assertTrue(look.raised)
        assertEquals(Color.White, look.content)
        assertEquals(0.3f, look.flash.alpha, 0.01f)
        assertEquals(0.1f, look.settle.alpha, 0.01f)
    }

    @Test
    fun focusedCurrentPageFlashesBrighterAndKeepsTheBar() {
        val look = menuRowLook(focused = true, current = true)
        assertTrue(look.bar)
        assertEquals(0.5f, look.flash.alpha, 0.01f)
        assertEquals(0.2f, look.settle.alpha, 0.01f)
    }

    @Test
    fun otherRowsStayFlatAndGrey() {
        val look = menuRowLook(focused = false, current = false)
        assertFalse(look.bar)
        assertFalse(look.raised)
        assertEquals(OverwatchColors.MenuIdle, look.content)
    }
}
