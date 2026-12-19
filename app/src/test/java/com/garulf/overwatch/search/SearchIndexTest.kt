package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private fun app(label: String) = LaunchableApp(
        packageName = "pkg.${label.lowercase().replace(' ', '.')}",
        activityName = "Main",
        label = label,
        isLeanback = true,
    )

    private fun rankAll(
        query: String,
        apps: List<LaunchableApp>,
        plex: List<PlexItem>,
        games: List<GameEntry> = emptyList(),
        videos: List<YouTubeVideo> = emptyList(),
    ) = SearchIndex.merge(
        SearchIndex.apps(apps), SearchIndex.media(plex), SearchIndex.games(games), SearchIndex.videos(videos),
    ).search(query)

    private fun titles(query: String, vararg labels: String) =
        rankAll(query, labels.map(::app), emptyList()).map { it.title }

    @Test
    fun prefixBeatsWordPrefixBeatsSubstring() {
        assertEquals(
            listOf("Music Player", "YouTube Music", "Emulator"),
            titles("mu", "Emulator", "YouTube Music", "Music Player"),
        )
    }

    @Test
    fun diacriticsIgnored() {
        assertEquals(listOf("Pokémon"), titles("pokemon", "Pokémon", "Plex"))
    }

    @Test
    fun blankQueryEmpty() {
        assertTrue(titles("   ", "Plex", "Music").isEmpty())
    }

    @Test
    fun noMatchEmpty() {
        assertTrue(titles("zzz", "Plex", "Music").isEmpty())
    }

    @Test
    fun toleratesOneInsertionDeletionSubstitutionOrAdjacentSwapInAWord() {
        val index = SearchIndex.apps(listOf(app("The Matrix")))
        listOf("matrrix", "matrx", "matrex", "matirx", "the matirx").forEach { query ->
            assertEquals(query, "The Matrix", index.search(query).single().title)
        }
        assertTrue(index.search("mattixx").isEmpty())
        assertTrue(titles("plx", "Plex").isEmpty())
        assertTrue(titles("a".repeat(33), "a".repeat(32)).isEmpty())
    }

    @Test
    fun directMatchesBeatAliasesAndMisspellings() {
        val movie = plexItem(title = "One").copy(titleSort = "Matrix")
        val apps = listOf("Matrix Reloaded", "Matrix", "The Matrix", "Matrik", "Animatrix").map(::app)
        val hits = rankAll("matrix", apps, listOf(movie))
        assertEquals(listOf("Matrix", "Matrix Reloaded", "The Matrix", "Animatrix", "One", "Matrik"), hits.map { it.title })
    }

    @Test
    fun matchesInitialsJoinedWordsAndAlternateTitles() {
        assertEquals(listOf("YouTube"), titles("yt", "YouTube"))
        assertEquals(listOf("YouTube"), titles("you tube", "YouTube"))
        assertEquals(listOf("Spider-Man"), titles("spiderman", "Spider-Man"))
        assertEquals(listOf("The Lord of the Rings"), titles("lotr", "The Lord of the Rings"))
        val game = steamEntry(9, "Grand Theft Auto V")
        assertEquals("steam:9", rankAll("gta", emptyList(), emptyList(), listOf(game)).single().key)
        assertEquals("Portal", rankAll("test channel", emptyList(), emptyList(), videos = listOf(video("Portal"))).single().title)
    }

    @Test
    fun usageBreaksTiesWithoutOverridingTitleQuality() {
        val apps = listOf("Play", "Play A", "Play B", "Play C", "Play D", "Replay").map(::app)
        val index = SearchIndex.apps(apps)
        val now = 100L * 86_400_000
        fun usage(i: Int, ageDays: Int, count: Int) =
            LaunchStat("owner", apps[i].itemKey, now - ageDays * 86_400_000L, count)
        val stats = listOf(usage(2, 40, 1), usage(3, 40, 30), usage(4, 0, 1), usage(5, 0, 1000)).associateBy { it.itemKey }
        assertEquals(
            listOf("Play", "Play D", "Play C", "Play B", "Play A", "Replay"),
            index.search("play", stats, now).map { it.title },
        )
        assertEquals(apps.map { it.label }, index.search("play").map { it.title })
    }

    @Test
    fun playbackAndViewsAlsoRankGamesAndMedia() {
        val now = 100L * 86_400_000
        val index = SearchIndex.merge(
            SearchIndex.apps(listOf(app("Star Chart"))),
            SearchIndex.media(listOf(plexItem(title = "Star Trek", viewCount = 2))),
            SearchIndex.games(listOf(steamEntry(1, "Star Wars", lastPlayedAt = now))),
        )
        assertEquals(listOf("Star Wars", "Star Trek", "Star Chart"), index.search("star", now = now).map { it.title })
    }

    @Test
    fun episodeAliasesIncludeTheShowAndNumberAndSkipSeasons() {
        val episode = plexItem("42", PlexKind.EPISODE, "Pilot").copy(grandparentTitle = "Lost", parentIndex = 1, index = 1)
        val season = plexItem("40", PlexKind.SEASON, "Pilot")
        val index = SearchIndex.merge(SearchIndex.media(listOf(episode, season)), SearchIndex.media(listOf(episode)))
        listOf("pilot", "lost pilot", "lost s1e1", "s1e1").forEach { query ->
            val hit = index.search(query).single()
            assertEquals("plex:42", hit.key)
            assertEquals(SearchKind.EPISODE, hit.kind)
            assertEquals(SearchTab.MOVIES_TV, hit.tab)
            assertEquals("S1 E1 · Lost", hit.typeLabel)
        }
    }

    @Test
    fun plexTitlesRanked() {
        val hits = rankAll(
            "ma",
            listOf(app("Maps")),
            listOf(
                plexItem(ratingKey = "1", kind = PlexKind.MOVIE, title = "Matrix"),
                plexItem(ratingKey = "2", kind = PlexKind.SHOW, title = "Mad Men"),
            ),
        )
        assertEquals(listOf("Mad Men", "Maps", "Matrix"), hits.map { it.title })
        assertEquals(listOf(SearchKind.SHOW, SearchKind.APP, SearchKind.MOVIE), hits.map { it.kind })
    }

    @Test
    fun diacriticsMatchPlex() {
        val hits = rankAll("amelie", emptyList(), listOf(plexItem(ratingKey = "1", kind = PlexKind.MOVIE, title = "Amélie")))
        assertEquals(listOf("Amélie"), hits.map { it.title })
    }

    @Test
    fun sameTitleOrdersAppThenMovieThenShow() {
        val hits = rankAll(
            "dune",
            listOf(app("Dune")),
            listOf(
                plexItem(ratingKey = "2", kind = PlexKind.SHOW, title = "Dune"),
                plexItem(ratingKey = "1", kind = PlexKind.MOVIE, title = "Dune"),
            ),
        )
        assertEquals(listOf(SearchKind.APP, SearchKind.MOVIE, SearchKind.SHOW), hits.map { it.kind })
    }

    @Test
    fun keysNeverCollide() {
        val hits = rankAll(
            "x",
            listOf(LaunchableApp("42", "Main", "X", true)),
            listOf(plexItem(ratingKey = "42", kind = PlexKind.MOVIE, title = "X")),
        )
        assertEquals(2, hits.map { it.key }.toSet().size)
        assertEquals(setOf("app:42", "plex:42"), hits.map { it.key }.toSet())
    }

    @Test
    fun gamesRanked() {
        val hits = rankAll(
            "po",
            listOf(app("Podcasts")),
            listOf(plexItem(ratingKey = "1", kind = PlexKind.MOVIE, title = "Poltergeist")),
            listOf(steamEntry(620, name = "Portal 2")),
        )
        assertEquals(listOf("Podcasts", "Poltergeist", "Portal 2"), hits.map { it.title })
        assertEquals(listOf(SearchKind.APP, SearchKind.MOVIE, SearchKind.GAME), hits.map { it.kind })
        assertEquals("steam:620", hits.last().key)
    }

    @Test
    fun gameDiacritics() {
        val hits = rankAll("cafe", emptyList(), emptyList(), listOf(steamEntry(7, name = "Café Ünïcode")))
        assertEquals(listOf("Café Ünïcode"), hits.map { it.title })
    }

    @Test
    fun sameTitleOrdersGameLast() {
        val hits = rankAll(
            "dune",
            listOf(app("Dune")),
            listOf(plexItem(ratingKey = "1", kind = PlexKind.SHOW, title = "Dune")),
            listOf(steamEntry(9, name = "Dune")),
        )
        assertEquals(listOf(SearchKind.APP, SearchKind.SHOW, SearchKind.GAME), hits.map { it.kind })
    }

    private fun video(title: String) =
        YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", title, 1L)

    @Test
    fun videosRanked() {
        val hits = rankAll("fi", listOf(app("Files")), emptyList(), videos = listOf(video("First Video")))
        assertEquals(listOf("Files", "First Video"), hits.map { it.title })
        assertEquals(listOf(SearchKind.APP, SearchKind.VIDEO), hits.map { it.kind })
        assertEquals("youtube:v0000000001", hits.last().key)
    }

    @Test
    fun videoKindSortsLast() {
        val hits = rankAll("podcasts", listOf(app("Podcasts")), emptyList(), videos = listOf(video("Podcasts")))
        assertEquals(listOf(SearchKind.APP, SearchKind.VIDEO), hits.map { it.kind })
    }
}
