package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexTag
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.ui.DetailRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsSectionsTest {
    private val movie = plexItem(ratingKey = "7")
    private val rich = PlexRichDetail(
        tagline = "Tag",
        studio = "Paramount Pictures",
        contentRating = "PG-13",
        releaseDate = "2016-11-11",
        genres = listOf("Drama", "Sci-Fi"),
        collection = PlexTag("44", "Arrival"),
        cast = listOf(PlexPerson("1", "Amy Adams", "Louise Banks", "/p/1")),
        directors = listOf(PlexPerson("2", "Denis Villeneuve", null, null)),
        writers = listOf(PlexPerson("3", "Eric Heisserer", null, null)),
        ratings = listOf(PlexRating(RatingSource.ROTTEN_TOMATOES, critic = true, value = 9.4)),
        video = "4K · Dolby Vision",
        audio = "English (TrueHD 7.1)",
    )

    @Test
    fun movieRowsFollowTheDesignOrder() {
        assertEquals(
            listOf(
                DetailRow("Director", "Denis Villeneuve"),
                DetailRow("Writers", "Eric Heisserer"),
                DetailRow("Studio", "Paramount Pictures"),
                DetailRow("Genres", "Drama, Sci-Fi"),
                DetailRow("Rated", "PG-13"),
                DetailRow("Released", "11 Nov 2016"),
                DetailRow("Ratings", "RT 94%"),
                DetailRow("Video", "4K · Dolby Vision"),
                DetailRow("Audio", "English (TrueHD 7.1)"),
            ),
            movieDetailRows(rich),
        )
    }

    @Test
    fun episodeRowsLeaveOutStudioAndGenres() {
        assertEquals(
            listOf("Director", "Writers", "Aired", "Rated", "Video", "Audio"),
            episodeDetailRows(rich).map { it.label },
        )
    }

    @Test
    fun showRowsStartWithTheNetwork() {
        assertEquals(
            listOf("Network", "Studio", "Genres", "Rated", "First aired", "Ratings"),
            showDetailRows(rich.copy(network = "HBO")).map { it.label },
        )
    }

    @Test
    fun rowsWithoutDataAreLeftOut() {
        assertEquals(listOf(DetailRow("Studio", "A24")), movieDetailRows(PlexRichDetail(studio = "A24")))
        assertTrue(movieDetailRows(null).isEmpty())
    }

    @Test
    fun badDatesAreLeftOut() {
        assertNull(formatReleaseDate("soon"))
        assertNull(formatReleaseDate(null))
    }

    @Test
    fun movieSectionsAreCastThenRelatedThenCollection() {
        val related = listOf(RelatedRow("More like this", listOf(plexItem("8"))))
        val collection = listOf(plexItem("7"), plexItem("9"))
        val sections = movieSections(movie, rich, related, collection)
        assertEquals(listOf("Cast & crew", "More like this", "Arrival collection"), sections.map { it.title })
        val people = (sections[0] as DetailsSection.People).people
        assertEquals(listOf("Louise Banks", "Director", "Writer"), people.map { it.subtitle })
        assertEquals(listOf("9"), (sections[2] as DetailsSection.Posters).items.map { it.ratingKey })
    }

    @Test
    fun aCollectionAlreadyShownByARelatedRowIsSkipped() {
        val related = listOf(RelatedRow("More like this", listOf(plexItem("9"))))
        val sections = movieSections(movie, rich, related, listOf(plexItem("7"), plexItem("9")))
        assertEquals(listOf("Cast & crew", "More like this"), sections.map { it.title })
    }

    @Test
    fun emptySectionsAreLeftOut() {
        assertTrue(movieSections(movie, PlexRichDetail(), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun episodeSectionsAreGuestsTheSeasonAndTheShowCast() {
        val episode = plexItem(ratingKey = "302", kind = PlexKind.EPISODE).copy(parentIndex = 1)
        val season = listOf(plexItem("301", PlexKind.EPISODE), episode, plexItem("303", PlexKind.EPISODE))
        val show = PlexRichDetail(cast = listOf(PlexPerson("9", "Ada Lane", "Mara", null)))
        val sections = episodeSections(episode, rich, season, show)
        assertEquals(listOf("Guest stars", "More from Season 1", "Cast"), sections.map { it.title })
        assertEquals(listOf("301", "303"), (sections[1] as DetailsSection.Posters).items.map { it.ratingKey })
    }

    @Test
    fun showSectionsAreTheCastThenRelatedRows() {
        val sections = showSections(rich, listOf(RelatedRow("More like this", listOf(plexItem("8")))))
        assertEquals(listOf("Cast", "More like this"), sections.map { it.title })
    }

    @Test
    fun initialsUseTheFirstAndLastNames() {
        assertEquals("AA", initialsOf("Amy Adams"))
        assertEquals("DV", initialsOf("Denis  Villeneuve"))
        assertEquals("C", initialsOf("Cher"))
    }
}
