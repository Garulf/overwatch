package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfSelectionTest {
    private fun shelf(vararg names: String): List<ShelfItem> =
        names.map { ShelfEntry(LaunchableApp("pkg.$it", "$it.Main", it, true), null, false) }

    private fun key(name: String) = "app:pkg.$name"

    @Test
    fun keyedItemWinsOverStoredIndex() {
        assertEquals(0, resolveSelectedIndex(shelf("B", "A", "C"), key("B"), fallbackIndex = 1))
    }

    @Test
    fun keyFollowsReorder() {
        assertEquals(2, resolveSelectedIndex(shelf("A", "C", "B"), key("B"), fallbackIndex = 1))
    }

    @Test
    fun removedKeyFallsBackToClampedIndex() {
        assertEquals(1, resolveSelectedIndex(shelf("A", "C"), key("B"), fallbackIndex = 5))
        assertEquals(1, resolveSelectedIndex(shelf("A", "C", "D"), key("B"), fallbackIndex = 1))
    }

    @Test
    fun noKeyUsesClampedIndex() {
        assertEquals(2, resolveSelectedIndex(shelf("A", "B", "C"), null, fallbackIndex = 2))
        assertEquals(0, resolveSelectedIndex(emptyList(), null, fallbackIndex = 3))
    }

    @Test
    fun removalIsDetected() {
        assertTrue(selectionRemoved(shelf("A", "C"), key("B")))
        assertFalse(selectionRemoved(shelf("A", "B"), key("B")))
        assertFalse(selectionRemoved(shelf("A"), null))
    }
}
