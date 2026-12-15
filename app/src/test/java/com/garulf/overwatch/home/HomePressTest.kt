package com.garulf.overwatch.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomePressTest {
    @Test
    fun homeAwayFromMostRecentSelectsIt() {
        assertEquals(HomePress.SELECT_MOST_RECENT, homePressAction(onMostRecent = false))
    }

    @Test
    fun homeOnMostRecentOpensMenu() {
        assertEquals(HomePress.OPEN_MENU, homePressAction(onMostRecent = true))
    }
}
