package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlexMemoTest {
    @Test
    fun memoForgetsOldEntriesAndOverflow() {
        var now = 0L
        val memo = PlexMemo<String>(capacity = 2, maxAgeMs = 100, clock = { now })
        memo.put("a", "1", "one")
        memo.put("a", "2", "two")
        memo.get("a", "1")
        memo.put("a", "3", "three")
        assertNull(memo.get("a", "2"))
        assertEquals("one", memo.get("a", "1"))
        now = 100
        assertNull(memo.get("a", "1"))
    }

    @Test
    fun memoClearsOneProfile() {
        val memo = PlexMemo<String>(capacity = 4, maxAgeMs = Long.MAX_VALUE, clock = { 0 })
        memo.put("a", "1", "a1")
        memo.put("b", "1", "b1")
        memo.clearProfile("a")
        assertNull(memo.get("a", "1"))
        assertEquals("b1", memo.get("b", "1"))
    }
}
