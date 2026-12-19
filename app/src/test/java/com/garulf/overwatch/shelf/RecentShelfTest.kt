package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.hostOnlyEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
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
        games: List<GameEntry> = emptyList(),
        videos: List<YouTubeVideo> = emptyList(),
    ): List<String> {
        val shelf = buildRecentShelf(all, stats, prefs, limit = Int.MAX_VALUE)
        return mixShelf(shelf, mediaShelfEntries(media, stats, now) + gameShelfEntries(games, stats, now) + videoShelfEntries(videos, stats, now), limit).map {
            when (it) {
                is ResumeShelfEntry -> it.card.title
                is ShelfEntry -> it.app.label
                is MediaShelfEntry -> "m" + it.item.ratingKey
                is GameShelfEntry -> "g" + it.entry.key.substringAfter(':')
                is VideoShelfEntry -> "v" + it.video.videoId
            }
        }
    }

    private fun gameStat(key: String, at: Long) = LaunchStat(profile, key, at, 1)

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
    fun unlaunchedAppsStayInApps() {
        val result = mix(listOf(stat(a, 100)), listOf(media("1", viewedAt = 5)))
        assertEquals(listOf("A", "m1"), result)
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

    @Test
    fun gamesJoinByLastPlayed() {
        val result = mix(listOf(stat(a, 100)), listOf(media("1", viewedAt = 150)), games = listOf(steamEntry(620, lastPlayedAt = now - 10)))
        assertEquals(listOf("g620", "m1", "A"), result.take(3))
    }

    @Test
    fun localLaunchBeatsSteamTime() {
        val entries = gameShelfEntries(listOf(steamEntry(620, lastPlayedAt = now - 5 * day)), listOf(gameStat("steam:620", now - day)), now)
        assertEquals(now - day, entries.single().lastUsedAt)
    }

    @Test
    fun steamTimeBeatsOlderLaunch() {
        val entries = gameShelfEntries(listOf(steamEntry(620, lastPlayedAt = now - 10)), listOf(gameStat("steam:620", now - 99)), now)
        assertEquals(now - 10, entries.single().lastUsedAt)
    }

    @Test
    fun oldGamesLeftOut() {
        val fresh = steamEntry(1, lastPlayedAt = now - 90 * day)
        val stale = steamEntry(2, lastPlayedAt = now - 91 * day)
        val staleLaunch = steamEntry(3, lastPlayedAt = null)
        val entries = gameShelfEntries(listOf(fresh, stale, staleLaunch), listOf(gameStat("steam:3", now - 91 * day)), now)
        assertEquals(listOf("steam:1"), entries.map { it.itemKey })
    }

    @Test
    fun neverPlayedGamesLeftOut() {
        assertTrue(gameShelfEntries(listOf(steamEntry(5)), emptyList(), now).isEmpty())
    }

    @Test
    fun atMostTenGames() {
        val games = (1..15).map { steamEntry(it, lastPlayedAt = now - it * 1000L) }
        val entries = gameShelfEntries(games, emptyList(), now)
        assertEquals(10, entries.size)
        assertEquals("steam:1", entries.first().itemKey)
        assertEquals("steam:10", entries.last().itemKey)
    }

    @Test
    fun hostOnlyNeedsLaunch() {
        val host = hostOnlyEntry("Desktop")
        assertTrue(gameShelfEntries(listOf(host), emptyList(), now).isEmpty())
        assertEquals(1, gameShelfEntries(listOf(host), listOf(gameStat(host.key, now - day)), now).size)
        assertTrue(gameShelfEntries(listOf(host), listOf(gameStat(host.key, now - 91 * day)), now).isEmpty())
    }

    @Test
    fun pinnedAppsStayFirstWithGames() {
        val result = mix(emptyList(), emptyList(), listOf(pref(d, pinned = true)), games = listOf(steamEntry(620, lastPlayedAt = now)))
        assertEquals(listOf("D", "g620"), result.take(2))
    }

    @Test
    fun tiesPutNonAppsFirst() {
        val result = mix(
            listOf(stat(a, now - day)),
            listOf(media("2", viewedAt = now - day)),
            games = listOf(steamEntry(620, lastPlayedAt = now - day)),
        )
        assertEquals(listOf("m2", "g620", "A"), result.take(3))
    }

    private val hour = 60 * 60 * 1000L

    private fun video(id: String, publishedAt: Long, channel: String = "01") =
        YouTubeVideo(id, ChannelId("UC00000000000000000000$channel"), "Channel $channel", "Title $id", publishedAt)

    private fun videoStat(id: String, at: Long) = LaunchStat(profile, "youtube:$id", at, 1)

    @Test
    fun onlyRecentLaunchesTurnSuggestionsIntoRecentVideos() {
        val previews = (1..5).map { video("v$it", now - hour).copy(channelId = ChannelId(""), channelTitle = null) }
        val stats = (1..3).map { videoStat("v$it", now - it * hour) } + videoStat("v4", now - 8 * day)
        val entries = videoShelfEntries(emptyList(), stats, now, previews = previews)
        assertEquals(listOf("v1", "v2", "v3"), entries.map { it.video.videoId })
        assertTrue(entries.all { it.source == VideoShelfEntry.Source.PREVIEW })
        assertEquals(now - hour, entries.first().lastUsedAt)
    }

    @Test
    fun watchedVideosUseRealViewingTimesAndMergeWithUploadsById() {
        val upload = video("same", now - day)
        val preview = upload.copy(channelTitle = null, publishedAt = 0)
        val history = HistoryState(true, listOf(
            HistoryEntry(preview, 20_000, 60_000, now - hour),
            HistoryEntry(video("gone", 0), 30_000, 60_000, now - 2 * hour),
            HistoryEntry(video("old", 0, "02"), 30_000, 60_000, now - 8 * day),
            HistoryEntry(video("unknown", 0, "02"), 30_000, 60_000, 0),
        ))
        val entries = videoShelfEntries(
            listOf(upload), listOf(videoStat("same", now - 3 * hour)), now,
            previews = listOf(preview), history = history,
        )
        assertEquals(listOf(upload, video("gone", 0)), entries.map { it.video })
        assertEquals(listOf(now - hour, now - 2 * hour), entries.map { it.lastUsedAt })
        assertTrue(videoShelfEntries(emptyList(), emptyList(), now, history = history.copy(enabled = false)).isEmpty())
    }

    @Test
    fun uploadDateAloneNeverHidesTheYouTubeApp() {
        val youtube = app("YouTube").copy(packageName = YOUTUBE_TV_PACKAGE)
        val apps = listOf(ShelfEntry(youtube, lastLaunchedAt = now - hour, pinned = false))
        val upload = video("fresh", now - 1000)
        fun mixed(stats: List<LaunchStat>) = mixShelf(apps, videoShelfEntries(listOf(upload), stats, now))
        assertTrue(mixed(emptyList()).contains(apps.single()))
        assertTrue(mixed(listOf(videoStat("fresh", now - 2 * hour))).contains(apps.single()))
        assertEquals(listOf("youtube:fresh"), mixed(listOf(videoStat("fresh", now - hour))).map { it.itemKey })
    }

    @Test
    fun videosJoinByLastUse() {
        val result = mix(listOf(stat(a, now - 300), videoStat("x", now - 100)), listOf(media("1", viewedAt = now - 200)), videos = listOf(video("x", now - day)))
        assertEquals(listOf("vx", "m1", "A"), result.take(3))
    }

    @Test
    fun oldUploadsLeftOut() {
        assertTrue(videoShelfEntries(listOf(video("x", now - 4 * day)), emptyList(), now).isEmpty())
    }

    @Test
    fun launchedUploadStaysAWeek() {
        val old = video("x", now - 10 * day)
        val kept = videoShelfEntries(listOf(old), listOf(videoStat("x", now - 6 * day)), now)
        assertEquals(now - 6 * day, kept.single().lastUsedAt)
        assertTrue(videoShelfEntries(listOf(old), listOf(videoStat("x", now - 8 * day)), now).isEmpty())
    }

    @Test
    fun atMostFiveVideos() {
        val videos = (1..8).map { video("v$it", now - it * hour, channel = "0$it") }
        val entries = videoShelfEntries(videos, videos.map { videoStat(it.videoId, it.publishedAt) }, now)
        assertEquals(listOf("v1", "v2", "v3", "v4", "v5"), entries.map { it.video.videoId })
    }

    @Test
    fun atMostTwoPerChannel() {
        val videos = listOf(
            video("a1", now - 1 * hour), video("a2", now - 2 * hour), video("a3", now - 3 * hour),
            video("b1", now - 4 * hour, channel = "02"),
        )
        assertEquals(listOf("a1", "a2", "b1"), videoShelfEntries(videos, videos.map { videoStat(it.videoId, it.publishedAt) }, now).map { it.video.videoId })
    }

    @Test
    fun newUploadsAloneDoNotCountAsActivity() {
        val entries = videoShelfEntries(
            listOf(video("fresh", now - 2 * hour), video("day", now - 25 * hour, channel = "02")),
            emptyList(),
            now,
        )
        assertTrue(entries.isEmpty())
    }

    @Test
    fun newerPublicationTimestampDoesNotOverrideLastUse() {
        val entries = videoShelfEntries(listOf(video("x", now)), listOf(videoStat("x", now - hour)), now)
        assertEquals(now - hour, entries.single().lastUsedAt)
    }

    @Test
    fun pinnedAppsStayFirstWithVideos() {
        val result = mix(
            listOf(stat(c, 50), videoStat("x", now - 10)),
            emptyList(),
            prefs = listOf(pref(b, pinned = true, order = 0)),
            videos = listOf(video("x", now - 10)),
        )
        assertEquals(listOf("B", "vx", "C"), result.take(3))
    }

    @Test
    fun perChannelCapAppliesBeforeTheLimit() {
        val videos = (1..4).map { video("a$it", now - it * hour) } +
            (1..4).map { video("b$it", now - (4 + it) * hour, channel = "0${it + 1}") }
        val ids = videoShelfEntries(videos, videos.map { videoStat(it.videoId, it.publishedAt) }, now).map { it.video.videoId }
        assertEquals(listOf("a1", "a2", "b1", "b2", "b3"), ids)
    }
}
