package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.steamEntry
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
