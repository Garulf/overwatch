package com.garulf.overwatch.next.live

import com.garulf.overwatch.plex.live.HALF_HOUR_MS
import com.garulf.overwatch.plex.live.LIVE_HOUR
import com.garulf.overwatch.plex.live.LIVE_NOON
import com.garulf.overwatch.plex.live.programme
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTimelineTest {
    private val from = LIVE_NOON
    private val until = LIVE_NOON + 24 * LIVE_HOUR

    @Test
    fun holesInTheScheduleBecomeEmptySlots() {
        val first = programme("First", from - LIVE_HOUR, from + LIVE_HOUR)
        val late = programme("Late", from + 2 * LIVE_HOUR, from + 3 * LIVE_HOUR)
        assertEquals(
            listOf(
                Slot(from, from + LIVE_HOUR, first),
                Slot(from + LIVE_HOUR, from + 2 * LIVE_HOUR, null),
                Slot(from + 2 * LIVE_HOUR, from + 3 * LIVE_HOUR, late),
                Slot(from + 3 * LIVE_HOUR, until, null),
            ),
            slots(listOf(first, late), from, until),
        )
    }

    @Test
    fun aChannelWithoutAScheduleIsOneEmptySlot() {
        assertEquals(listOf(Slot(from, until, null)), slots(emptyList(), from, until))
    }

    @Test
    fun overlappingProgrammesNeverOverlapInTheGuide() {
        val long = programme("Long", from, from + 2 * LIVE_HOUR)
        val inside = programme("Inside", from + HALF_HOUR_MS, from + LIVE_HOUR)
        val after = programme("After", from + LIVE_HOUR, from + 3 * LIVE_HOUR)
        val day = slots(listOf(long, inside, after), from, from + 3 * LIVE_HOUR)
        assertEquals(listOf("Long", "After"), day.map { it.programme?.title })
        assertEquals(day[0].endMs, day[1].startMs)
    }

    @Test
    fun theGuideStaysOnNowUntilAnotherTimeIsPicked() {
        val now = from + 25 * 60_000L
        assertEquals(now, cursorTime(null, now, from, until))
        val playing = Slot(from, from + LIVE_HOUR, null)
        val later = Slot(from + LIVE_HOUR, from + 2 * LIVE_HOUR, null)
        assertEquals(null, pickOf(playing, now))
        assertEquals(later.startMs, cursorTime(pickOf(later, now), now, from, until))
        val muchLater = from + 5 * LIVE_HOUR
        assertEquals(muchLater + 1, cursorTime(later.startMs, muchLater + 1, muchLater, until))
    }

    @Test
    fun theWindowFollowsTheCursorAndStaysInsideTheDay() {
        assertEquals(from, windowFor(from + LIVE_HOUR, from, from, until))
        assertEquals(from + 4 * LIVE_HOUR, windowFor(from + 4 * LIVE_HOUR + 1, from, from, until))
        assertEquals(from + LIVE_HOUR, windowFor(from + LIVE_HOUR, from + 4 * LIVE_HOUR, from, until))
        assertEquals(until - WINDOW_MS, windowFor(until - 1, from, from, until))
    }
}
