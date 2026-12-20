package com.garulf.overwatch.plex.player

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ChannelTest {
    @Test fun rotatesProgramsWithOptionalBreaksAndNoImmediateRepeats() {
        val channel = Channel(listOf(1L, 2L, 9L), listOf(9L), false, Random(4))
        val order = List(8) { channel.advance() }
        assertEquals(listOf(9L, 9L, 9L, 9L), order.filterIndexed { i, _ -> i % 2 == 1 })
        assertEquals(setOf(1L, 2L), setOf(order[0], order[2]))
        assertNotEquals(order[2], order[4])
        assertNull(Channel(listOf(9L), listOf(9L), false).advance())
        val solo = Channel(listOf(3L), emptyList(), false)
        repeat(3) { assertEquals(3L, solo.advance()) }
    }
}
