package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.liveChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveWatchedTest {
    private val a = liveChannel("a")
    private val b = liveChannel("b")
    private val told = mutableListOf<LiveChannel>()
    private val watched = LiveWatched(told::add)

    private fun watch(channel: LiveChannel, seconds: Int, playing: Boolean = true) =
        repeat(seconds * 2) { watched.tick(channel, playing, 500) }

    @Test
    fun aMinuteCountsOnce() {
        watch(a, 59)
        assertTrue(told.isEmpty())
        watch(a, 1)
        assertEquals(listOf(a), told)
        watch(a, 300)
        assertEquals(listOf(a), told)
    }

    @Test
    fun changingChannelStartsOver() {
        watch(a, 59)
        watch(b, 59)
        watch(a, 59)
        assertTrue(told.isEmpty())
        watch(a, 1)
        assertEquals(listOf(a), told)
    }

    @Test
    fun aPauseDoesNotCount() {
        watch(a, 30)
        watch(a, 600, playing = false)
        watch(a, 29)
        assertTrue(told.isEmpty())
        watch(a, 1)
        assertEquals(listOf(a), told)
    }
}
