package com.garulf.overwatch.next.ui

import androidx.compose.ui.unit.dp
import com.garulf.overwatch.shell.MenuItem
import org.junit.Assert.assertEquals
import org.junit.Test

class NextRailTest {
    @Test
    fun aMenuIsCentredOnItsRowUntilItMeetsAnEdge() {
        assertEquals(200.dp - 44.dp, menuTop(200.dp, options = 2, limit = 492.dp))
        assertEquals(24.dp, menuTop(40.dp, options = 4, limit = 492.dp))
        assertEquals(24.dp + 492.dp - 160.dp, menuTop(500.dp, options = 4, limit = 492.dp))
    }

    @Test
    fun aLongMenuFillsTheScreenBetweenItsMargins() {
        assertEquals(24.dp, menuTop(300.dp, options = 40, limit = 492.dp))
    }

    @Test
    fun theRailListsSectionsInTheUsersOrder() {
        val rows = railSections(
            listOf(MenuItem.TV_SHOWS, MenuItem.HOME, MenuItem.MOVIES, MenuItem.SETTINGS, MenuItem.POWER),
            current = MenuItem.MOVIES,
            onChoose = {},
        )
        assertEquals(listOf("TV shows", "Movies"), rows.map { it.label })
        assertEquals(listOf(false, true), rows.map { it.current })
    }

    @Test
    fun theRailKeepsThePageYouAreOnWhenTheMenuHidesIt() {
        val rows = railSections(listOf(MenuItem.HOME, MenuItem.MOVIES), current = MenuItem.APPS, onChoose = {})
        assertEquals(listOf(MenuItem.MOVIES.name, MenuItem.APPS.name), rows.map { it.key })
    }
}
