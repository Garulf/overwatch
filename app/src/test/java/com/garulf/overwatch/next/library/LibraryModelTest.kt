package com.garulf.overwatch.next.library

import com.garulf.overwatch.next.section.CardPlace
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.RailLinks
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.PlayFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryModelTest {
    private val noLinks = RailLinks({}, {}, {})

    private val film = plexItem("1").copy(title = "Arrival", year = 2016, durationMs = 116 * 60_000L)
    private val show = plexItem("2", PlexKind.SHOW).copy(title = "Severance", year = 2022, leafCount = 19, viewedLeafCount = 9)
    private val episode = plexItem("3", PlexKind.EPISODE).copy(title = "Pilot", grandparentTitle = "Severance", parentIndex = 1, index = 2)

    @Test
    fun episodesAreNamedAfterTheirShow() {
        val entry = LibraryEntry.Title(episode)
        assertEquals("Severance", entry.title)
        assertEquals("S1 E2 · Pilot", entry.subtitle)
        assertEquals("2016", LibraryEntry.Title(film).subtitle)
        assertEquals("Yesterday", LibraryEntry.Title(film, date = "Yesterday").subtitle)
    }

    @Test
    fun theWatchedLineCountsEpisodesAndMeasuresFilms() {
        assertEquals("9/19 watched", watchState(show)?.label)
        assertFalse(watchState(show)!!.done)
        assertTrue(watchState(show.copy(viewedLeafCount = 19))!!.done)
        assertNull(watchState(film))
        assertEquals("50% watched", watchState(film.copy(viewOffsetMs = 58 * 60_000L))?.label)
        assertEquals("Watched", watchState(film.copy(viewCount = 2))?.label)
        assertTrue(watchState(film.copy(viewCount = 2))!!.done)
    }

    @Test
    fun listRowsShowTheYearRuntimeAndProgress() {
        val columns = rowColumns(LibraryEntry.Title(film.copy(viewOffsetMs = 58 * 60_000L)))
        assertEquals(listOf("2016", "1 h 56 m", "50%"), listOf(columns.year, columns.runtime, columns.status))
        assertTrue(rowColumns(LibraryEntry.Title(film.copy(viewCount = 1))).watched)
        assertEquals("4", rowColumns(LibraryEntry.Group(PlexCollection("9", "Road trips", null, "Films", 4))).status)
    }

    @Test
    fun theHeaderNamesWhatNarrowsTheTitles() {
        val sections = listOf(PlexSection("10", PlexKind.MOVIE, "Family"))
        val query = LibraryQuery(section = "10", filter = PlayFilter.UNWATCHED, minutes = 90)
        assertEquals(listOf("Family", "Unwatched", "Under 90 min"), query.narrowing(sections))
        assertEquals(emptyList<String>(), query.copy(view = LibraryView.Recent).narrowing(sections))
    }

    @Test
    fun countsAreInTheSingularForOne() {
        val query = LibraryQuery()
        assertEquals("1 title", LibraryPage(query, listOf(LibraryEntry.Title(film)), "").count)
        assertEquals("0 titles", LibraryPage(query, emptyList(), "").count)
        assertNull(LibraryPage(query, null, "").count)
    }

    @Test
    fun episodesGetWideCardsAndMixedListsGetPosters() {
        val episodes = listOf(LibraryEntry.Title(episode))
        val films = listOf(LibraryEntry.Title(film))
        assertEquals(SectionLayout.PICTURES, layoutFor(episodes, asList = false))
        assertEquals(SectionLayout.POSTERS, layoutFor(episodes + films, asList = false))
        assertEquals(SectionLayout.ROWS, layoutFor(films, asList = true))
        assertEquals(SectionLayout.ROWS, layoutFor(listOf(LibraryEntry.Channel("shuffle", "Movie shuffle", null) {}), asList = false))
    }

    @Test
    fun aPlaceFallsBackToTheNearestCardWhenItsOwnIsGone() {
        val entries = listOf("a", "b", "c").map { LibraryEntry.Title(plexItem(it)) }
        val place = CardPlace()
        assertEquals(0, place.indexIn(entries))
        place.moveTo("title-c", 2)
        assertEquals(2, place.indexIn(entries))
        assertEquals(1, place.indexIn(entries.take(2)))
        assertNull(place.entryIn(emptyList()))
    }

    @Test
    fun sortAndFilterOnlyApplyToTitles() {
        val actions = RailActions(noLinks, {}, {}, save = null)
        fun keys(view: LibraryView) =
            libraryRows(RailChoices(LibraryQuery(view), listOf(view), emptyList(), asList = false, byRuntime = true), actions).map { it.key }
        assertEquals(listOf("search", "browse", "sort", "filter", "layout", "more"), keys(LibraryView.Titles))
        assertEquals(listOf("search", "browse", "layout", "more"), keys(LibraryView.Collections))
        assertEquals(listOf("search", "browse", "more"), keys(LibraryView.Channels))
    }

    @Test
    fun choosingAnOrderAsksForThatOrder() {
        val asked = mutableListOf<LibraryQuery>()
        val actions = RailActions(noLinks, { asked += it }, {}, save = null)
        val rows = libraryRows(RailChoices(LibraryQuery(), emptyList(), emptyList(), asList = false, byRuntime = false), actions)
        val order = rows.first { it.key == "sort" }.options
        assertEquals("Title", order.single { it.checked }.label)
        order.first { it.label == ClientOrder.RELEASED.label }.onChoose()
        assertEquals(listOf(LibraryQuery(order = ClientOrder.RELEASED)), asked)
    }
}
