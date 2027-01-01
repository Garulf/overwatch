package com.garulf.overwatch.plex.live

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveGuideTest {
    private var now = LIVE_NOON
    private var on = LiveOrigin.entries.toSet()
    private var person: String? = "someone"
    private val a = liveChannel("a")
    private val b = liveChannel("b")
    private val antenna = liveChannel("7.1", LiveOrigin.TUNER)
    private val free = FakeLiveSource(lineup = listOf(a, b), schedule = mapOf(a.id to listOf(programme("One", now, now + LIVE_HOUR))))
    private val tuner = FakeLiveSource(LiveOrigin.TUNER, listOf(antenna))
    private val guide = LiveGuide(listOf(free, tuner), { on }, { person }) { now }

    @Test
    fun oneBrokenSourceLeavesTheOther() = runTest {
        tuner.problem = "No tuner"
        val found = guide.channels()
        assertEquals(listOf(a, b), found.value)
        assertEquals("No tuner", found.problem)
        tuner.problem = null
        assertEquals(Loaded(listOf(a, b, antenna)), guide.channels())
    }

    @Test
    fun aSourceThatIsTurnedOffIsNotAsked() = runTest {
        on = setOf(LiveOrigin.TUNER)
        assertEquals(listOf(antenna), guide.channels().value)
        assertEquals(emptyList<String>(), free.calls)
        on = setOf(LiveOrigin.FREE, LiveOrigin.TUNER)
        assertEquals(listOf(a, b, antenna), guide.channels().value)
    }

    @Test
    fun aCategoryIsOnlyAskedOfItsOwnSource() = runTest {
        assertEquals(listOf(antenna), guide.channels(LiveCategory("tuner", "My tuner", LiveOrigin.TUNER)).value)
        assertEquals(emptyList<String>(), free.calls)
    }

    @Test
    fun anEmptyLineupIsAskedForAgain() = runTest {
        tuner.lineup = emptyList()
        guide.channels()
        tuner.lineup = listOf(antenna)
        assertEquals(listOf(a, b, antenna), guide.channels().value)
    }

    @Test
    fun anotherPlexUserNeverSeesWhatTheLastOneHad() = runTest {
        guide.channels()
        guide.programmes(listOf(a), now, now + LIVE_HOUR)
        person = "someone else"
        free.lineup = listOf(b)
        free.schedule = emptyMap()
        assertEquals(listOf(b, antenna), guide.channels().value)
        assertEquals(mapOf(a.id to emptyList<Programme>()), guide.programmes(listOf(a), now, now + LIVE_HOUR).value)
    }

    @Test
    fun theLineupIsKeptForADay() = runTest {
        guide.channels()
        now += LINEUP_MAX_AGE_MS - 1
        guide.channels()
        assertEquals(1, free.calls.size)
        now += 1
        guide.channels()
        assertEquals(2, free.calls.size)
    }

    @Test
    fun onlyOldOrUnknownSchedulesAreAskedForAgain() = runTest {
        assertEquals(setOf(a.id), guide.programmes(listOf(a), now, now + LIVE_HOUR).value.keys)
        guide.programmes(listOf(a, b), now, now + LIVE_HOUR)
        guide.programmes(listOf(a, b), now, now + LIVE_HOUR)
        assertEquals(listOf("programmes 1", "programmes 1"), free.calls)
        now += SCHEDULE_MAX_AGE_MS
        guide.programmes(listOf(a, b), now, now + LIVE_HOUR)
        assertEquals("programmes 2", free.calls.last())
    }

    @Test
    fun anOldScheduleStaysWhenTheSourceFails() = runTest {
        guide.programmes(listOf(a), now, now + LIVE_HOUR)
        now += SCHEDULE_MAX_AGE_MS
        free.problem = "Offline"
        val found = guide.programmes(listOf(a), now, now + LIVE_HOUR)
        assertEquals("One", found.value.getValue(a.id).single().title)
        assertEquals("Offline", found.problem)
    }

    @Test
    fun aChannelIsTunedByItsOwnSource() = runTest {
        guide.tune(antenna)
        assertEquals(listOf("tune 7.1"), tuner.calls)
        assertEquals(emptyList<String>(), free.calls)
        assertNull(tuner.problem)
    }
}
