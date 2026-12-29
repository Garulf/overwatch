package com.garulf.overwatch.next.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.key
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRowsTest {
    private val app = SearchResult.App(LaunchableApp("pkg.moon", "Main", "Moon Reader", isLeanback = true))
    private val movie = SearchResult.Media(plexItem(ratingKey = "1", kind = PlexKind.MOVIE, title = "Moon"))
    private val sequel = SearchResult.Media(plexItem(ratingKey = "2", kind = PlexKind.MOVIE, title = "Moonrise"))
    private val show = SearchResult.Media(plexItem(ratingKey = "3", kind = PlexKind.SHOW, title = "Moon Knight"))

    @Test
    fun theRowWithTheBestMatchLeadsAndKeepsTheRanking() {
        val rows = foundRows(listOf(movie, app, show, sequel))
        assertEquals(listOf("Movies", "Apps", "TV shows"), rows.map { it.heading })
        assertEquals(listOf(movie.key, sequel.key), rows.first().entries.map { it.key })
    }

    @Test
    fun onlyPlexTitlesArePosters() {
        val shapes = foundRows(listOf(movie, app, show)).associate { it.heading to it.shape }
        assertEquals(mapOf("Movies" to NextShape.POSTER, "Apps" to NextShape.LANDSCAPE, "TV shows" to NextShape.POSTER), shapes)
    }

    @Test
    fun nothingFoundMakesNoRows() = assertEquals(emptyList<FoundRow>(), foundRows(emptyList()))
}
