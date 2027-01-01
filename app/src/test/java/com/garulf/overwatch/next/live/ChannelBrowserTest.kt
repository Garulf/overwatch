package com.garulf.overwatch.next.live

import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.live.player.ALL_CHANNELS
import com.garulf.overwatch.plex.live.player.FAVORITE_CHANNELS
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.programme
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelBrowserTest {
    private val channels = listOf("a", "b", "c", "d").map { liveChannel(it) }
    private val all = LiveList(ALL_CHANNELS, channels)
    private val favorites = LiveList(FAVORITE_CHANNELS, listOf(channels[1], channels[3]))

    private fun browser(watched: Int = 0, list: LiveList = all) = ChannelBrowser(listOf(all, favorites), list.channels, channels[watched])

    @Test
    fun itStartsOnTheChannelThatIsOnInTheListItCameFrom() {
        val browser = browser(watched = 3, favorites)
        assertEquals(favorites, browser.list)
        assertEquals(channels[3], browser.selected)
        assertEquals(0, browser.steps)
    }

    @Test
    fun theListGoesRoundBothWays() {
        val browser = browser()
        browser.step(-1)
        assertEquals(channels[3], browser.selected)
        repeat(6) { browser.step(1) }
        assertEquals(channels[1], browser.selected)
    }

    @Test
    fun anotherListKeepsTheChannelWhenItHasIt() {
        val browser = browser(watched = 2)
        browser.step(1)
        browser.turn(1)
        assertEquals(favorites, browser.list)
        assertEquals(channels[3], browser.selected)
        assertEquals(0, browser.steps)
        browser.turn(-1)
        browser.step(-1)
        browser.turn(1)
        assertEquals(channels[1], browser.selected)
    }

    @Test
    fun thereIsNothingPastTheLastList() {
        val browser = browser()
        browser.turn(-1)
        assertEquals(all, browser.list)
        browser.turn(1)
        browser.turn(1)
        assertEquals(favorites, browser.list)
    }

    @Test
    fun timeLeftIsRoundedUp() {
        val programme = programme("Morning", 0, 60 * 60_000L)
        assertEquals(60, minutesLeft(programme, 0))
        assertEquals(1, minutesLeft(programme, 59 * 60_000L + 30_000))
    }
}
