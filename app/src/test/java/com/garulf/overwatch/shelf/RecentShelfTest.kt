package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentShelfTest {
    private val profile = "owner"

    private fun app(name: String) = LaunchableApp("pkg.$name", "$name.Main", name, isLeanback = true)

    private val a = app("A")
    private val b = app("B")
    private val c = app("C")
    private val d = app("D")
    private val e = app("E")
    private val all = listOf(a, b, c, d, e)

    private fun stat(app: LaunchableApp, at: Long, count: Int = 1) =
        LaunchStat(profile, app.itemKey, at, count)

    private fun pref(app: LaunchableApp, pinned: Boolean = false, hidden: Boolean = false, order: Int = 0) =
        AppPref(profile, app.packageName, pinned, hidden, order)

    private fun labels(entries: List<ShelfEntry>) = entries.map { it.app.label }

    @Test
    fun pinnedFirstInPinOrder() {
        val result = buildRecentShelf(
            all,
            listOf(stat(a, 500)),
            listOf(pref(b, pinned = true, order = 1), pref(d, pinned = true, order = 0)),
        )
        assertEquals(listOf("D", "B", "A"), labels(result).take(3))
        assertTrue(result[0].pinned)
        assertTrue(!result[2].pinned)
    }

    @Test
    fun launchedByRecency() {
        val result = buildRecentShelf(all, listOf(stat(a, 100), stat(c, 300), stat(e, 200)), emptyList())
        assertEquals(listOf("C", "E", "A", "B", "D"), labels(result))
        assertEquals(300L, result[0].lastLaunchedAt)
        assertEquals(null, result[3].lastLaunchedAt)
    }

    @Test
    fun freshInstallFillsAToZ() {
        assertEquals(listOf("A", "B", "C", "D", "E"), labels(buildRecentShelf(all, emptyList(), emptyList())))
    }

    @Test
    fun hiddenExcluded() {
        val result = buildRecentShelf(all, listOf(stat(c, 900)), listOf(pref(c, hidden = true)))
        assertEquals(listOf("A", "B", "D", "E"), labels(result))
    }

    @Test
    fun allHiddenGivesEmpty() {
        val result = buildRecentShelf(all, emptyList(), all.map { pref(it, hidden = true) })
        assertTrue(result.isEmpty())
    }

    @Test
    fun statsForUninstalledIgnored() {
        val result = buildRecentShelf(all, listOf(LaunchStat(profile, "app:gone.pkg", 999, 3)), emptyList())
        assertEquals(5, result.size)
        assertTrue(result.none { it.app.packageName == "gone.pkg" })
    }

    @Test
    fun limitRespected() {
        val many = (1..30).map { app("App%02d".format(it)) }
        assertEquals(20, buildRecentShelf(many, emptyList(), emptyList(), limit = 20).size)
    }

    @Test
    fun mostUsedSortsByCountThenLabel() {
        val stats = listOf(stat(d, 1, count = 5), stat(b, 1, count = 5), stat(e, 1, count = 9))
        val result = sortApps(all, stats, emptyList(), AppOrder.MOST_USED)
        assertEquals(listOf("E", "B", "D", "A", "C"), result.map { it.label })
    }

    @Test
    fun aToZExcludesHidden() {
        val result = sortApps(listOf(c, a, b), emptyList(), listOf(pref(b, hidden = true)), AppOrder.A_TO_Z)
        assertEquals(listOf("A", "C"), result.map { it.label })
    }
}
