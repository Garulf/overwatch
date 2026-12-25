package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepairShareTest {
    private val share = RepairShare()

    @Test
    fun `counts only what was sent since the last call`() {
        assertEquals(40, share.percentSince(SentPackets(video = 1_000, repair = 400)))
        assertEquals(5, share.percentSince(SentPackets(video = 2_000, repair = 450)))
        assertNull(share.percentSince(SentPackets(video = 2_000, repair = 450)))
    }

    @Test
    fun `survives counters that wrap around`() {
        share.percentSince(SentPackets(video = -500, repair = -50))
        assertEquals(10, share.percentSince(SentPackets(video = 500, repair = 50)))
    }
}
