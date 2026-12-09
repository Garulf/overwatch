package com.garulf.overwatch.shell

import org.junit.Test
import org.junit.Assert.assertEquals

class ShellStateTest {
    @Test
    fun chooseSectionClosesMenu() {
        val next = reduce(ShellState(Section.HOME, Overlay.Menu), ShellEvent.Choose(MenuItem.APPS))
        assertEquals(ShellState(Section.APPS, null), next)
    }

    @Test
    fun choosePowerOpensPowerMenu() {
        val next = reduce(ShellState(Section.HOME, Overlay.Menu), ShellEvent.Choose(MenuItem.POWER))
        assertEquals(ShellState(Section.HOME, Overlay.PowerMenu), next)
    }

    @Test
    fun backClosesOverlayFirst() {
        val state = ShellState(Section.APPS, Overlay.QuickAccess(QuickTab.WEATHER))
        assertEquals(ShellState(Section.APPS, null), reduce(state, ShellEvent.Back))
    }

    @Test
    fun backFromSectionGoesHome() {
        assertEquals(ShellState(Section.HOME, null), reduce(ShellState(Section.SETTINGS, null), ShellEvent.Back))
    }

    @Test
    fun backOnBareHomeIsNoOp() {
        assertEquals(ShellState(Section.HOME, null), reduce(ShellState(Section.HOME, null), ShellEvent.Back))
    }

    @Test
    fun homeIntentResetsEverything() {
        assertEquals(ShellState(Section.HOME, null), reduce(ShellState(Section.SETTINGS, Overlay.Search), ShellEvent.HomeIntent))
    }

    @Test
    fun openMenuFromAnySection() {
        assertEquals(ShellState(Section.APPS, Overlay.Menu), reduce(ShellState(Section.APPS, null), ShellEvent.OpenMenu))
    }
}
