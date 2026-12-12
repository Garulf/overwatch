package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexRichDetailTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/plex/$name")).readText()

    private fun rich(name: String) = checkNotNull(parsePlexDetail(fixture(name))?.rich)

    @Test
    fun movieTextFieldsMapped() {
        val rich = rich("metadata-movie-rich.json")
        assertEquals("3% Body Fat. 1% Brain Activity.", rich.tagline)
        assertEquals("Paramount Pictures", rich.studio)
        assertEquals("PG-13", rich.contentRating)
        assertEquals("2001-09-28", rich.releaseDate)
        assertEquals(listOf("Comedy"), rich.genres)
        assertEquals(PlexTag("44", "Zoolander"), rich.collection)
    }

    @Test
    fun castKeepsCharacterAndPhoto() {
        val cast = rich("metadata-movie-rich.json").cast
        assertEquals(listOf("Ben Stiller", "Owen Wilson", "Christine Taylor"), cast.map { it.name })
        assertEquals(PlexPerson("252", "Ben Stiller", "Derek Zoolander", "https://metadata-static.plex.tv/people/ben.jpg"), cast[0])
        assertNull(cast[2].thumb)
    }

    @Test
    fun crewKeepsDirectorsAndWriters() {
        val rich = rich("metadata-movie-rich.json")
        assertEquals(listOf("Ben Stiller"), rich.directors.map { it.name })
        assertEquals(listOf("Drake Sather", "Ben Stiller"), rich.writers.map { it.name })
    }

    @Test
    fun ratingListPreferredOverFlatFields() {
        val ratings = rich("metadata-movie-rich.json").ratings
        assertEquals(
            listOf(
                PlexRating(RatingSource.IMDB, critic = false, value = 6.5),
                PlexRating(RatingSource.ROTTEN_TOMATOES, critic = true, value = 6.4),
                PlexRating(RatingSource.ROTTEN_TOMATOES, critic = false, value = 7.8),
                PlexRating(RatingSource.TMDB, critic = false, value = 6.2),
            ),
            ratings,
        )
    }

    @Test
    fun flatRatingsUsedWithoutTheList() {
        assertEquals(
            listOf(PlexRating(RatingSource.TMDB, critic = false, value = 8.1)),
            rich("metadata-show-rich.json").ratings,
        )
        assertEquals(
            listOf(PlexRating(RatingSource.IMDB, critic = true, value = 7.9)),
            rich("metadata-episode-rich.json").ratings,
        )
    }

    @Test
    fun ratingsRenderAsPlainText() {
        assertEquals(
            "IMDb 6.5 · RT 64% · Audience 78% · TMDB 6.2",
            ratingsText(rich("metadata-movie-rich.json").ratings),
        )
        assertEquals("IMDb 7.9", ratingsText(rich("metadata-episode-rich.json").ratings))
        assertNull(ratingsText(emptyList()))
    }

    @Test
    fun dolbyVisionWinsOverHdr10() {
        assertEquals("4K · Dolby Vision", rich("metadata-movie-rich.json").video)
    }

    @Test
    fun hlgDetected() {
        assertEquals("1080p · HLG", rich("metadata-episode-rich.json").video)
    }

    @Test
    fun hdr10WithoutDolbyVision() {
        val body = """{"MediaContainer":{"Metadata":[{"ratingKey":"1","type":"movie","Media":[{"videoResolution":"720",
            "Part":[{"id":1,"Stream":[{"id":2,"streamType":1,"colorTrc":"smpte2084"}]}]}]}]}}"""
        assertEquals("720p · HDR10", parsePlexDetail(body)?.rich?.video)
    }

    @Test
    fun audioIsTheSelectedTrack() {
        assertEquals("English (TrueHD 7.1)", rich("metadata-movie-rich.json").audio)
    }

    @Test
    fun audioFallsBackToTheFirstTrack() {
        assertEquals("English (EAC3 5.1)", rich("metadata-episode-rich.json").audio)
    }

    @Test
    fun showKeepsNetworkAndCast() {
        val rich = rich("metadata-show-rich.json")
        assertEquals("HBO", rich.network)
        assertEquals(listOf("Drama", "Mystery"), rich.genres)
        assertEquals(listOf("Mara", "Theo"), rich.cast.map { it.role })
        assertNull(rich.video)
    }

    @Test
    fun absentFieldsLeaveAnEmptyDetail() {
        val rich = checkNotNull(parsePlexDetail(fixture("metadata-movie.json"))?.rich)
        assertNull(rich.tagline)
        assertNull(rich.studio)
        assertNull(rich.collection)
        assertTrue(rich.cast.isEmpty())
        assertTrue(rich.genres.isEmpty())
        assertTrue(rich.ratings.isEmpty())
        assertEquals("1080p", rich.video)
    }

    @Test
    fun castIsCapped() {
        val roles = (1..40).joinToString(",") { """{"id":$it,"tag":"Actor $it"}""" }
        val body = """{"MediaContainer":{"Metadata":[{"ratingKey":"1","type":"movie","Role":[$roles]}]}}"""
        assertEquals(CAST_CAP, parsePlexDetail(body)?.rich?.cast?.size)
    }
}
