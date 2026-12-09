package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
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

    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    private fun media(
        key: String,
        viewedAt: Long? = null,
        kind: PlexKind = PlexKind.MOVIE,
        addedAt: Long? = null,
        viewOffsetMs: Long = 0,
    ): PlexItem = plexItem(key, kind, viewOffsetMs = viewOffsetMs).copy(lastViewedAt = viewedAt, addedAt = addedAt)

    private fun mediaStat(key: String, at: Long) = LaunchStat(profile, "plex:$key", at, 1)

    private fun mix(
        stats: List<LaunchStat>,
        media: List<PlexItem>,
        prefs: List<AppPref> = emptyList(),
        limit: Int = 20,
    ): List<String> {
        val shelf = buildRecentShelf(all, stats, prefs, limit = Int.MAX_VALUE)
        return mixShelf(shelf, mediaShelfEntries(media, stats, now), limit).map {
            when (it) {
                is ShelfEntry -> it.app.label
                is MediaShelfEntry -> "m" + it.item.ratingKey
            }
        }
    }

    @Test
    fun mediaJoinsByLastUse() {
        val result = mix(listOf(stat(a, 100), stat(c, 300)), listOf(media("1", viewedAt = 200)))
        assertEquals(listOf("C", "m1", "A"), result.take(3))
    }

    @Test
    fun pinnedAppsStayFirst() {
        val result = mix(emptyList(), listOf(media("1", viewedAt = now)), listOf(pref(d, pinned = true)))
        assertEquals(listOf("D", "m1"), result.take(2))
    }

    @Test
    fun unlaunchedAppsAfterMedia() {
        val result = mix(listOf(stat(a, 100)), listOf(media("1", viewedAt = 5)))
        assertEquals(listOf("A", "m1", "B", "C", "D", "E"), result)
    }

    @Test
    fun localLaunchBeatsOlderViewTime() {
        val entries = mediaShelfEntries(listOf(media("9", viewedAt = 100)), listOf(mediaStat("9", 400)), now)
        assertEquals(400L, entries.single().lastUsedAt)
    }

    @Test
    fun showLaunchSortsItsEpisode() {
        val episode = media("5", kind = PlexKind.EPISODE).copy(grandparentRatingKey = "3", addedAt = 50)
        val entries = mediaShelfEntries(listOf(episode), listOf(mediaStat("3", 700)), now)
        assertEquals(700L, entries.single().lastUsedAt)
    }

    @Test
    fun showLaunchIgnoredForMovies() {
        val movie = media("5", addedAt = 50).copy(grandparentRatingKey = "3")
        assertEquals(50L, mediaShelfEntries(listOf(movie), listOf(mediaStat("3", 700)), now).single().lastUsedAt)
    }

    @Test
    fun addedAtOnlyWhenNothingElse() {
        val entries = mediaShelfEntries(listOf(media("5", addedAt = 50)), emptyList(), now)
        assertEquals(50L, entries.single().lastUsedAt)
    }

    @Test
    fun nextEpisodeStaysAheadOfAppsAfterBinge() {
        val next = media("6", kind = PlexKind.EPISODE, addedAt = 10).copy(grandparentRatingKey = "3")
        val result = mixShelf(
            buildRecentShelf(all, listOf(stat(a, 500)), emptyList(), limit = Int.MAX_VALUE),
            mediaShelfEntries(listOf(next), listOf(mediaStat("3", 900)), now),
        )
        assertEquals("m6", (result.first() as MediaShelfEntry).let { "m" + it.item.ratingKey })
    }

    @Test
    fun watchedEpisodeGetsNoTag() {
        val watched = media("1", kind = PlexKind.EPISODE, addedAt = now - day).copy(viewCount = 1)
        assertEquals(null, mediaShelfEntries(listOf(watched), emptyList(), now).single().tag)
    }

    @Test
    fun viewTimeBeatsOlderLaunch() {
        val entries = mediaShelfEntries(listOf(media("9", viewedAt = 500)), listOf(mediaStat("9", 400)), now)
        assertEquals(500L, entries.single().lastUsedAt)
    }

    @Test
    fun mediaTiesComeBeforeAppsThenByKey() {
        val result = mix(listOf(stat(a, 200)), listOf(media("2", viewedAt = 200), media("1", viewedAt = 200)))
        assertEquals(listOf("m1", "m2", "A"), result.take(3))
    }

    @Test
    fun limitAcrossKinds() {
        val result = mix(listOf(stat(a, 100)), listOf(media("1", viewedAt = 300), media("2", viewedAt = 200)), limit = 2)
        assertEquals(listOf("m1", "m2"), result)
    }

    @Test
    fun newEpisodeTagRules() {
        fun tag(addedDaysAgo: Int, offset: Long = 0) = mediaShelfEntries(
            listOf(media("1", kind = PlexKind.EPISODE, addedAt = now - addedDaysAgo * day, viewOffsetMs = offset)),
            emptyList(),
            now,
        ).single().tag
        assertEquals("NEW EPISODE", tag(6))
        assertEquals(null, tag(8))
        assertEquals(null, tag(6, offset = 60_000))
    }
}
