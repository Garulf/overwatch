package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.play.finishAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekPreviewTest {
    @Test
    fun rapidTapsCorrectFromTheSameOrigin() {
        val first = SeekPreview(50_000).step(true)
        val second = first.step(true)
        val third = second.step(true)
        assertEquals(60_000L, first.target(0))
        assertEquals(80_000L, second.target(0))
        assertEquals(170_000L, third.target(0))
        assertEquals(90_000L, third.target(90_000))
        assertEquals(second, third.step(false))
        assertEquals(0L, SeekPreview(1000).step(false).target(0))
    }

    @Test
    fun finishDependsOnResumePositionAndSpeed() {
        assertEquals(4000L, finishAt(1000, 8000, 2000, 2f))
        assertEquals(9000L, finishAt(1000, 8000, 0, 1f))
        assertNull(finishAt(1000, null, 0, 1f))
        assertNull(finishAt(1000, 5000, 5000, 1f))
    }
}
