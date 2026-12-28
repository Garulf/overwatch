package com.garulf.overwatch.cameras.ui

import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.Clip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CameraTextTest {
    private val start = 1_800_000_000.0
    private val startMs = 1_800_000_000_000L
    private val clip = Clip("a", "porch", start, start + 20, false, null, emptyList())

    private fun age(ms: Long, of: Clip = clip) = clipAge(of, startMs + ms) { "at $it" }

    @Test
    fun clipAges() {
        assertEquals("1 min ago", age(-5_000))
        assertEquals("1 min ago", age(30_000))
        assertEquals("59 min ago", age(59 * 60_000L))
        assertEquals("1h ago", age(60 * 60_000L))
        assertEquals("11h ago", age(12 * 60 * 60_000L - 1))
        assertEquals("at $startMs", age(12 * 60 * 60_000L))
        assertEquals("Now", age(20 * 60 * 60_000L, clip.copy(end = null)))
    }

    @Test
    fun pictureAges() {
        assertEquals(listOf("1s", "3s", "59s", "2 min"), listOf(0L, 3_400L, 59_999L, 121_000L).map(::pictureAge))
    }

    @Test
    fun neighborsWrapAround() {
        val cameras = listOf(Camera("a", "A"), Camera("b", "B"), Camera("c", "C"))
        assertEquals("b", cameras.neighbor("a", 1)?.id)
        assertEquals("a", cameras.neighbor("c", 1)?.id)
        assertEquals("c", cameras.neighbor("a", -1)?.id)
        assertEquals("a", cameras.neighbor("gone", 1)?.id)
        assertNull(emptyList<Camera>().neighbor("a", 1))
    }

    @Test
    fun rowsStartWithTheFirstLargeTileAndEveryThirdSmallOne() {
        assertEquals(listOf(0, 2, 5, 8), (0..9).filter(::startsRow))
    }
}
