package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.OWNER_PROFILE
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgrammeAboutTest {
    private val film = Programme("Saltwater", null, null, 0, LIVE_HOUR, kind = PlexKind.MOVIE, year = 2021)
    private val episode = Programme("Fog", "Harbor", "A fog.", 0, LIVE_HOUR, kind = PlexKind.EPISODE, rich = PlexRichDetail(releaseDate = "2019-05-03"))
    private val cast = listOf(PlexPerson("1", "Ada Vale", "Keeper", null))

    @Test
    fun aMovieNeedsTheSameNameAndAboutTheSameYear() {
        val owned = plexItem("1", title = "saltwater").copy(year = 2020)
        assertEquals(owned, film.matchIn(listOf(owned, plexItem("2", title = "Salt"))))
        assertNull(film.matchIn(listOf(owned.copy(year = 1994))))
        assertNull(film.copy(year = null, rich = PlexRichDetail(releaseDate = "1994-02-01")).matchIn(listOf(owned)))
        assertNull(film.matchIn(listOf(owned.copy(kind = PlexKind.SHOW))))
    }

    @Test
    fun aShowCannotHaveStartedAfterTheEpisodeAired() {
        val show = plexItem("1", PlexKind.SHOW, "Harbor").copy(year = 2018)
        val remake = show.copy(ratingKey = "2", year = 2024)
        assertEquals(show, episode.matchIn(listOf(show, remake)))
        assertNull(episode.matchIn(listOf(remake)))
    }

    @Test
    fun twoThatFitAreNoneAndSoIsAProgrammeOfUnknownKind() {
        val one = plexItem("1", title = "Saltwater")
        assertNull(film.matchIn(listOf(one, one.copy(ratingKey = "2"))))
        assertNull(film.copy(kind = null).matchIn(listOf(one)))
    }

    @Test
    fun theLibraryFillsOnlyTheGaps() = runTest {
        val library = FakePlexLibrary()
        library.libraryItems.value = listOf(plexItem("1", title = "Saltwater").copy(summary = "A keeper waits."))
        library.richDetails = mapOf("1" to PlexRichDetail(contentRating = "PG", releaseDate = "2021-03-14", genres = listOf("Drama"), cast = cast))
        val found = library.complete(film.copy(rich = PlexRichDetail(contentRating = "PG-13")), OWNER_PROFILE)
        assertEquals("A keeper waits.", found.summary)
        assertEquals(PlexRichDetail(contentRating = "PG-13", releaseDate = "2021-03-14", genres = listOf("Drama"), cast = cast), found.rich)
    }

    @Test
    fun aShowsFirstDateIsNotTheEpisodes() {
        val show = plexItem("1", PlexKind.SHOW, "Harbor").copy(summary = "A town by the sea.")
        val found = episode.copy(summary = null, rich = null).filledFrom(show, PlexRichDetail(releaseDate = "2018-01-01", cast = cast))
        assertNull(found.summary)
        assertEquals(PlexRichDetail(cast = cast), found.rich)
    }

    @Test
    fun aProgrammeNobodyOwnsStaysAsItIs() = runTest {
        assertEquals(film, FakePlexLibrary().complete(film, OWNER_PROFILE))
    }
}
