package com.garulf.overwatch.shell

import com.garulf.overwatch.ui.sound.UiSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShellSoundTest {
    private val home = ShellState()
    private val onPage = ShellState(section = Section.MOVIES, pages = listOf(Page.Details("1")))

    private fun after(state: ShellState, event: ShellEvent) = shellSound(state, reduce(state, event))

    @Test
    fun theSideMenuFliesInAndOut() {
        assertEquals(UiSound.OPEN_SIDE_MENU, after(home, ShellEvent.OpenMenu))
        assertEquals(UiSound.CLOSE_SIDE_MENU, after(home.copy(overlay = Overlay.Menu), ShellEvent.Back))
    }

    @Test
    fun choosingASectionClosesTheMenuEvenFromAPage() {
        assertEquals(UiSound.CLOSE_SIDE_MENU, after(onPage.copy(overlay = Overlay.Menu), ShellEvent.Choose(MenuItem.GAMES)))
    }

    @Test
    fun quickAccessSoundsLikeTheSideMenu() {
        assertEquals(UiSound.OPEN_SIDE_MENU, after(home, ShellEvent.OpenQuickAccess(QuickTab.WEATHER)))
        assertEquals(UiSound.CLOSE_SIDE_MENU, after(home.copy(overlay = Overlay.QuickAccess(QuickTab.WEATHER)), ShellEvent.Back))
    }

    @Test
    fun switchingQuickAccessTabsIsNotAMenuSound() {
        val open = home.copy(overlay = Overlay.QuickAccess(QuickTab.WEATHER))
        assertNull(after(open, ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS)))
    }

    @Test
    fun thePowerMenuIsAModal() {
        assertEquals(UiSound.SHOW_MODAL, after(home.copy(overlay = Overlay.Menu), ShellEvent.Choose(MenuItem.POWER)))
        assertEquals(UiSound.HIDE_MODAL, after(home.copy(overlay = Overlay.PowerMenu), ShellEvent.Back))
    }

    @Test
    fun pagesGoInAndOut() {
        assertEquals(UiSound.INTO_GAME_DETAIL, after(home, ShellEvent.OpenPage(Page.Game("g"))))
        assertEquals(UiSound.INTO_GAME_DETAIL, after(onPage, ShellEvent.OpenPage(Page.Show("2"))))
        assertEquals(UiSound.OUT_OF_GAME_DETAIL, after(onPage, ShellEvent.Back))
    }

    @Test
    fun aSearchResultOpeningAPageGoesIn() {
        assertEquals(UiSound.INTO_GAME_DETAIL, after(home.copy(overlay = Overlay.Search), ShellEvent.OpenPage(Page.Details("1"))))
    }

    @Test
    fun nothingChangedIsSilent() {
        assertNull(shellSound(onPage, onPage))
        assertNull(after(home, ShellEvent.Back))
    }
}
