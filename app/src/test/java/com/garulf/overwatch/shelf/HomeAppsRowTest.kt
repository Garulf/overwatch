package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAppsRowTest {
    private val profile = "owner"

    private fun app(name: String) = LaunchableApp("pkg.$name", "$name.Main", name, isLeanback = true)

    private val a = app("A")
    private val b = app("B")
    private val c = app("C")
    private val d = app("D")
    private val e = app("E")
    private val all = listOf(a, b, c, d, e)

    private fun count(app: LaunchableApp, n: Int) = LaunchStat(profile, app.itemKey, 1L, n)

    private fun pref(app: LaunchableApp, pinned: Boolean = false, hidden: Boolean = false, order: Int = 0) =
        AppPref(profile, app.packageName, pinned, hidden, order)

    private fun labels(row: List<LaunchableApp>) = row.map { it.label }

    @Test
    fun pinnedComeFirstInPinOrderThenMostUsed() {
        val row = homeAppsRow(
            all,
            listOf(count(a, 9), count(c, 5), count(e, 2)),
            listOf(pref(d, pinned = true, order = 1), pref(b, pinned = true, order = 0)),
        )
        assertEquals(listOf("B", "D", "A", "C", "E"), labels(row))
    }

    @Test
    fun pinsOnlyKeepsVisiblePinsInOrder() {
        val prefs = listOf(pref(a, pinned = true, hidden = true), pref(c, pinned = true), pref(b, pinned = true, order = 1))
        val row = homeAppsRow(all, listOf(count(d, 9)), prefs, includeUnpinned = false)
        assertEquals(listOf("C", "B"), labels(row))
    }

    @Test
    fun hiddenPinnedAppIsLeftOut() {
        val row = homeAppsRow(all, emptyList(), listOf(pref(b, pinned = true, hidden = true), pref(c, pinned = true)))
        assertEquals(listOf("C", "A", "D", "E"), labels(row))
    }

    @Test
    fun equalCountsFallBackToLabel() {
        val row = homeAppsRow(all, listOf(count(e, 3), count(c, 3), count(a, 3)), emptyList())
        assertEquals(listOf("A", "C", "E", "B", "D"), labels(row))
    }

    @Test
    fun emptyProfileIsAToZ() {
        assertEquals(listOf("A", "B", "C", "D", "E"), labels(homeAppsRow(all, emptyList(), emptyList())))
    }

    @Test
    fun limitCapsPinnedAndRest() {
        val row = homeAppsRow(all, listOf(count(e, 9)), listOf(pref(d, pinned = true)), limit = 3)
        assertEquals(listOf("D", "E", "A"), labels(row))
    }

    @Test
    fun defaultLimitIsTwelve() {
        val many = (1..20).map { app("App%02d".format(it)) }
        assertEquals(12, homeAppsRow(many, emptyList(), emptyList()).size)
    }

    @Test
    fun pinnedAppNotInstalledIsIgnored() {
        val row = homeAppsRow(all, emptyList(), listOf(pref(app("gone"), pinned = true)))
        assertEquals(listOf("A", "B", "C", "D", "E"), labels(row))
    }
}
