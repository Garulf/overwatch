package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class ControllerRumbleTest {
    private val felt = mutableListOf<Pair<Int, RumbleLevel>>()
    private val waiting = mutableListOf<Pair<Long, () -> Unit>>()
    private var nowMs = 0L
    private val rumble = ControllerRumble(
        vibrate = { slot, level -> felt += slot to level },
        after = { delayMs, block -> waiting += delayMs to block },
        now = { nowMs },
    )
    private val weak = RumbleLevel(10, 0)
    private val strong = RumbleLevel(200, 90)

    @Test
    fun `a quick change is felt after a pause`() {
        rumble.request(0, weak)
        nowMs = 30
        rumble.request(0, strong)
        assertEquals(listOf(0 to weak), felt)
        val (delayMs, release) = waiting.single()
        assertEquals(70L, delayMs)
        nowMs = 100
        release()
        assertEquals(listOf(0 to weak, 0 to strong), felt)
    }

    @Test
    fun `stopping quiets what still vibrates and drops what was waiting`() {
        rumble.request(0, weak)
        rumble.request(0, strong)
        rumble.stop()
        waiting.single().second()
        assertEquals(listOf(0 to weak, 0 to RumbleLevel.OFF), felt)
    }

    @Test
    fun `stopping turns off a motor whose last change was still waiting`() {
        rumble.request(0, strong)
        nowMs = 200
        rumble.inputArrived(200)
        rumble.request(0, RumbleLevel.OFF)
        assertEquals(listOf(0 to strong), felt)
        rumble.stop()
        assertEquals(listOf(0 to strong, 0 to RumbleLevel.OFF), felt)
    }

    @Test
    fun `nothing is felt when rumble is off`() {
        rumble.enabled = false
        rumble.request(0, strong)
        assertEquals(emptyList<Pair<Int, RumbleLevel>>(), felt)
    }

    @Test
    fun `a controller reached directly never goes through Android`() {
        val sent = mutableListOf<Pair<Int, RumbleLevel>>()
        val direct = rumbleWith { slot, level, _ -> sent.add(slot to level) }
        direct.request(0, strong)
        direct.stop()
        assertEquals(listOf(0 to strong, 0 to RumbleLevel.OFF), sent)
        assertEquals(emptyList<Pair<Int, RumbleLevel>>(), felt)
    }

    @Test
    fun `a change that could not be sent directly goes through Android`() {
        var failed = {}
        rumbleWith { _, _, onFailed ->
            failed = onFailed
            true
        }.request(0, strong)
        assertEquals(emptyList<Pair<Int, RumbleLevel>>(), felt)
        failed()
        assertEquals(listOf(0 to strong), felt)
    }

    private fun rumbleWith(direct: (Int, RumbleLevel, () -> Unit) -> Boolean) = ControllerRumble(
        vibrate = { slot, level -> felt += slot to level },
        after = { delayMs, block -> waiting += delayMs to block },
        now = { nowMs },
        direct = direct,
    )
}
