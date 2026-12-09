package com.garulf.overwatch.apps

import com.garulf.overwatch.data.AppPref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinOrderTest {
    private val profile = "owner"

    private fun pinned(name: String, order: Int) = AppPref(profile, name, pinned = true, hidden = false, pinOrder = order)

    private fun List<AppPref>.apply(changed: List<AppPref>): List<AppPref> =
        filter { old -> changed.none { it.packageName == old.packageName } } + changed

    private fun List<AppPref>.pinOrder() =
        filter { it.pinned }.sortedBy { it.pinOrder }.map { it.packageName to it.pinOrder }

    private val abc = listOf(pinned("A", 0), pinned("B", 1), pinned("C", 2))

    @Test
    fun pinAppendsAtEnd() {
        val changed = pin(abc, "D", profile)
        assertEquals(listOf(AppPref(profile, "D", pinned = true, hidden = false, pinOrder = 3)), changed)
    }

    @Test
    fun moveLeftSwaps() {
        val result = abc.apply(movePinned(abc, "C", -1))
        assertEquals(listOf("A" to 0, "C" to 1, "B" to 2), result.pinOrder())
    }

    @Test
    fun moveClamps() {
        assertTrue(movePinned(abc, "A", -1).isEmpty())
        assertTrue(movePinned(abc, "C", 1).isEmpty())
    }

    @Test
    fun hideAlsoUnpins() {
        val result = abc.apply(setHidden(abc, "B", hidden = true, profileId = profile))
        val b = result.single { it.packageName == "B" }
        assertTrue(b.hidden)
        assertEquals(false, b.pinned)
        assertEquals(listOf("A" to 0, "C" to 1), result.pinOrder())
    }

    @Test
    fun unpinRenumbers() {
        val result = abc.apply(unpin(abc, "A"))
        assertEquals(listOf("B" to 0, "C" to 1), result.pinOrder())
        assertEquals(false, result.single { it.packageName == "A" }.pinned)
    }

    @Test
    fun unhideKeepsUnpinned() {
        val hidden = AppPref(profile, "H", pinned = false, hidden = true, pinOrder = 0)
        val changed = setHidden(abc + hidden, "H", hidden = false, profileId = profile)
        assertEquals(listOf(hidden.copy(hidden = false)), changed)
    }

    @Test
    fun canMoveIsFalseAtTheEnds() {
        val order = listOf("A", "B", "C")
        assertEquals(false, canMovePinned(order, "A", -1))
        assertEquals(true, canMovePinned(order, "A", 1))
        assertEquals(true, canMovePinned(order, "C", -1))
        assertEquals(false, canMovePinned(order, "C", 1))
        assertEquals(false, canMovePinned(order, "Z", 1))
    }
}
