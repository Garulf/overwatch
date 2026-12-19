package com.garulf.overwatch.activity

import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchTimerTest {
    private val a = ProfileId("a")
    private val b = ProfileId("b")
    private var viewer: ProfileId? = a
    private var uptime = 0L
    private val recorded = mutableListOf<Pair<ProfileId, Long>>()
    private val timer = WatchTimer({ uptime }, { viewer }) { profile, elapsed -> recorded += profile to elapsed }

    @Test
    fun onlyPlayingIntervalsCountAcrossCheckpointsPausesAndClose() {
        timer.sample(a, "one", false)
        uptime = 5_000
        timer.sample(a, "one", true)
        uptime = 65_000
        timer.sample(a, "one", true)
        uptime = 65_400
        timer.sample(a, "one", false)
        uptime = 270_000
        timer.sample(a, "one", true)
        uptime = 272_000
        timer.sample(a, "one", false)
        timer.sample(a, "one", false)
        assertEquals(listOf(a to 60_000L, a to 400L, a to 2_000L), recorded)
    }

    @Test
    fun overlappingPlayersNeverAddTwoClocksOrCloseTheNewSession() {
        timer.sample(a, "one", true)
        uptime = 1_000
        timer.sample(a, "two", true)
        uptime = 3_000
        timer.sample(a, "one", false)
        uptime = 4_000
        timer.sample(a, "two", false)
        assertEquals(listOf(a to 3_000L), recorded)
    }

    @Test
    fun losesTheIntervalOnLockSwitchOrUnexplainedGap() {
        timer.sample(a, "one", true)
        uptime = 1_000
        viewer = null
        timer.sample(a, "one", true)
        viewer = b
        uptime = 2_000
        timer.sample(a, "one", false)
        timer.sample(b, "two", true)
        uptime += MAX_INTERVAL_MS + 1
        timer.sample(b, "two", true)
        uptime += 4_000
        timer.sample(b, "two", false)
        assertEquals(listOf(b to 4_000L), recorded)
    }
}
