package com.garulf.overwatch.home.band

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import org.junit.Assert.*
import org.junit.Test

class ExtraRowsTest {
    private val view = MovieView("server", "1", "UNWATCHED", "ADDED", 90, "Weeknight movies")
    private val film = plexItem("1").copy(sectionKey = "1", durationMs = 89 * 60_000L)

    @Test
    fun savedFiltersExcludeUnknownRuntimeOtherSectionsAndWatchedFilms() {
        val newer = film.copy(ratingKey = "2", addedAt = 500L)
        val items = listOf(film, newer, film.copy(viewCount = 1), film.copy(sectionKey = "2"),
            film.copy(durationMs = 90 * 60_000L), film.copy(durationMs = null))
        assertEquals(listOf(newer, film), view.select(items))
        assertTrue(view.select(listOf(film.copy(viewCount = 1))).isEmpty())
    }

    @Test
    fun aSavedViewAndContinueRowUseOnlyTheLinkedLibrary() {
        val settings = HomeRows(layout = PersonalLayout(movies = view)).add(BandRowKind.SAVED_VIEW).add(BandRowKind.FINISH)
        val short = film.copy(viewOffsetMs = 70 * 60_000L)
        fun rows(id: String?) = settings.extraCards(LibraryAccess(id), listOf(film), listOf(short, film), emptyList(), emptyList(), 0L, 2026)
        assertEquals("Weeknight movies", settings.heading(BandRowKind.SAVED_VIEW))
        assertEquals(film, rows("server")[BandRowKind.SAVED_VIEW]?.single()?.media)
        assertNull(rows("other")[BandRowKind.SAVED_VIEW])
        assertNull(rows(null)[BandRowKind.FINISH])
        assertEquals(short, rows("server")[BandRowKind.FINISH]?.single()?.media)
    }

    @Test
    fun pinsRecheckAppVisibilityChannelAndViewer() {
        val id = "b".repeat(64)
        val show = plexItem("4", PlexKind.SHOW)
        val app = LaunchableApp("tv", "tv.Main", "TV", true)
        val channel = "channel/UC" + "a".repeat(22)
        val pins = linkedMapOf(app.itemKey to app.label, channel to "Cooking", "show/$id/4" to show.title)
        val cards = shortcutCards(pins, listOf(app), emptyList(), listOf(show), LibraryAccess(id, true))
        assertEquals(pins.keys.toList(), cards.map { it.shortcut })
        assertTrue(shortcutCards(pins, emptyList(), emptyList(), listOf(show), LibraryAccess("other")).isEmpty())
    }
}
