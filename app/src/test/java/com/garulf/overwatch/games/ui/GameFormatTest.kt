package com.garulf.overwatch.games.ui

import com.garulf.overwatch.ui.formatTwoWeeks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameFormatTest {
    @Test
    fun twoWeeksReadsAsHours() {
        assertEquals("3.6 HRS", formatTwoWeeks(216))
        assertEquals("1.0 HRS", formatTwoWeeks(60))
    }

    @Test
    fun twoWeeksHasAFloor() {
        assertEquals("0.1 HRS", formatTwoWeeks(6))
        assertEquals("0.1 HRS", formatTwoWeeks(1))
    }

    @Test
    fun twoWeeksRoundsHalfUp() = assertEquals("0.1 HRS", formatTwoWeeks(3))

    @Test
    fun playTimeZeroIsNull() = assertNull(formatPlayTime(0))

    @Test
    fun playTimeOneMinuteIsSingular() = assertEquals("1 minute", formatPlayTime(1))

    @Test
    fun playTimeUnderAnHourIsMinutes() = assertEquals("35 minutes", formatPlayTime(35))

    @Test
    fun playTimeAnHourOrMoreIsHours() {
        assertEquals("42.5 hours", formatPlayTime(2550))
        assertEquals("1.0 hours", formatPlayTime(60))
    }
}
