package com.garulf.overwatch.shell

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class ShellStateTest {
    @Test
    fun movieNightCoversMoviesAndItsDetailsUntilYouLeave() {
        val menu = ShellState(Section.GAMES, Overlay.Menu, listOf(Page.Game("440")))
        val movies = reduce(menu, ShellEvent.StartMovieNight)
        assertEquals(ShellState(Section.MOVIES, movieNight = true), movies)
        val details = reduce(movies, ShellEvent.OpenPage(Page.Details("1")))
        val overlay = reduce(details, ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS))
        assertTrue(overlay.movieNight)
        assertEquals(details, reduce(overlay, ShellEvent.Back))
        assertEquals(movies, reduce(details, ShellEvent.Back))
        assertEquals(movies, reduce(details, ShellEvent.Choose(MenuItem.MOVIES)))
        assertEquals(ShellState(), reduce(movies, ShellEvent.Back))
        assertEquals(ShellState(), reduce(details, ShellEvent.HomeIntent))
        assertEquals(ShellState(), reduce(overlay, ShellEvent.ProfileSwitched))
        assertEquals(ShellState(Section.GAMES), reduce(overlay, ShellEvent.Choose(MenuItem.GAMES)))
    }

    @Test
    fun endingMovieNightLeavesTheCurrentMovieOpen() {
        val details = ShellState(Section.MOVIES, pages = listOf(Page.Details("1")))
        val menu = details.copy(overlay = Overlay.Menu, movieNight = true)
        assertEquals(details, reduce(menu, ShellEvent.EndMovieNight))
    }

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
    fun profileSwitchResetsToHome() {
        val state = ShellState(Section.GAMES, Overlay.Search, listOf(Page.Game("440"), Page.Details("9")))
        assertEquals(ShellState(), reduce(state, ShellEvent.ProfileSwitched))
    }

    @Test
    fun openMenuFromAnySection() {
        assertEquals(ShellState(Section.APPS, Overlay.Menu), reduce(ShellState(Section.APPS, null), ShellEvent.OpenMenu))
    }

    @Test
    fun openPagePushes() {
        val state = ShellState(Section.MOVIES, Overlay.Menu)
        val next = reduce(state, ShellEvent.OpenPage(Page.Show("5")))
        assertEquals(ShellState(Section.MOVIES, null, listOf(Page.Show("5"))), next)
        assertEquals(listOf<Page>(Page.Show("5"), Page.Details("9")), reduce(next, ShellEvent.OpenPage(Page.Details("9"))).pages)
    }

    @Test
    fun backPopsPageBeforeSection() {
        val state = ShellState(Section.MOVIES, null, listOf(Page.Show("5"), Page.Details("9")))
        val next = reduce(state, ShellEvent.Back)
        assertEquals(ShellState(Section.MOVIES, null, listOf(Page.Show("5"))), next)
        assertEquals(ShellState(Section.MOVIES, null), reduce(next, ShellEvent.Back))
    }

    @Test
    fun backClosesOverlayBeforePage() {
        val state = ShellState(Section.MOVIES, Overlay.Search, listOf(Page.Details("9")))
        assertEquals(ShellState(Section.MOVIES, null, listOf(Page.Details("9"))), reduce(state, ShellEvent.Back))
    }

    @Test
    fun chooseClearsPages() {
        val state = ShellState(Section.MOVIES, Overlay.Menu, listOf(Page.Details("9")))
        assertEquals(ShellState(Section.APPS), reduce(state, ShellEvent.Choose(MenuItem.APPS)))
    }

    @Test
    fun homeIntentClearsPages() {
        val state = ShellState(Section.MOVIES, null, listOf(Page.Details("9")))
        assertEquals(ShellState(), reduce(state, ShellEvent.HomeIntent))
    }

    @Test
    fun homeIntentOnTheMainPageReturnsToRecent() {
        val change = ShellChange(ShellState(), ShellEvent.HomeIntent, ShellState())
        assertTrue(change.returnsToRecent())
    }

    @Test
    fun homeIntentAwayFromTheMainPageOnlyResetsTheShell() {
        listOf(
            ShellState(Section.MOVIES),
            ShellState(Section.HOME, Overlay.Menu),
            ShellState(Section.HOME, null, listOf(Page.Details("9"))),
        ).forEach { before ->
            assertFalse(ShellChange(before, ShellEvent.HomeIntent, ShellState()).returnsToRecent())
        }
    }

    @Test
    fun otherEventsOnTheMainPageDoNotReturnToRecent() {
        assertFalse(ShellChange(ShellState(), ShellEvent.Back, ShellState()).returnsToRecent())
        assertFalse(ShellChange(ShellState(), ShellEvent.ProfileSwitched, ShellState()).returnsToRecent())
    }

    @Test
    fun openPageEqualToTopIsIgnored() {
        val state = ShellState(Section.MOVIES, null, listOf(Page.Details("9")))
        assertEquals(state, reduce(state, ShellEvent.OpenPage(Page.Details("9"))))
    }

    @Test
    fun openGamePagePushes() {
        val next = reduce(ShellState(Section.GAMES, Overlay.Menu), ShellEvent.OpenPage(Page.Game("steam:440")))
        assertEquals(ShellState(Section.GAMES, null, listOf(Page.Game("steam:440"))), next)
    }

    @Test
    fun backPopsGamePage() {
        val state = ShellState(Section.GAMES, null, listOf(Page.Game("steam:440")))
        assertEquals(ShellState(Section.GAMES, null), reduce(state, ShellEvent.Back))
    }
    @Test
    fun openingAPageAlreadyInTheStackPopsBackToIt() {
        val state = ShellState(Section.MOVIES, null, listOf(Page.Details("1"), Page.Details("2"), Page.Details("3")))
        assertEquals(listOf<Page>(Page.Details("1")), reduce(state, ShellEvent.OpenPage(Page.Details("1"))).pages)
    }

    @Test
    fun theStackKeepsTheNewestPages() {
        val full = ShellState(Section.MOVIES, null, (1..PAGE_STACK_CAP).map { Page.Details("$it") })
        val next = reduce(full, ShellEvent.OpenPage(Page.Details("new")))
        assertEquals(PAGE_STACK_CAP, next.pages.size)
        assertEquals(Page.Details("2"), next.pages.first())
        assertEquals(Page.Details("new"), next.pages.last())
    }
}
