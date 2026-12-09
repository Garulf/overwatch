package com.garulf.overwatch.plex.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFormatTest {
    private fun left(minutes: Long, extraMs: Long = 0) =
        formatTimeLeft(plexItem(durationMs = 200 * 60_000L, viewOffsetMs = 200 * 60_000L - minutes * 60_000L - extraMs))

    @Test
    fun minutesLeft() = assertEquals("18 MIN", left(18))

    @Test
    fun hourAndMinutes() = assertEquals("1 HR 52 MIN", left(112))

    @Test
    fun hoursAndMinutes() = assertEquals("2 HRS 5 MIN", left(125))

    @Test
    fun wholeHours() = assertEquals("2 HRS", left(120))

    @Test
    fun partialMinuteRoundsUp() {
        val item = plexItem(durationMs = 60_000L * 100, viewOffsetMs = 60_000L * 100 - 30_000)
        assertEquals("1 MIN", formatTimeLeft(item))
    }

    @Test
    fun noDurationGivesNull() {
        assertNull(formatTimeLeft(plexItem(durationMs = null, viewOffsetMs = 5)))
        assertNull(formatRuntime(null))
    }

    @Test
    fun finishedGivesNull() = assertNull(formatTimeLeft(plexItem(durationMs = 1000, viewOffsetMs = 1000)))

    @Test
    fun runtime() {
        assertEquals("1 HR", formatRuntime(60 * 60_000L))
        assertEquals("1 HR 52 MIN", formatRuntime(112 * 60_000L))
    }

    @Test
    fun resolutions() {
        assertEquals("4K", formatResolution("4k"))
        assertEquals("1080p", formatResolution("1080"))
        assertEquals("720p", formatResolution("720"))
        assertEquals("SD", formatResolution("sd"))
        assertEquals("480", formatResolution("480"))
        assertNull(formatResolution(null))
    }
}
