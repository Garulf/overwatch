package com.garulf.overwatch.home.themes

import com.garulf.overwatch.plex.plexItem
import java.time.Month
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieThemesTest {
    private fun theme(key: String) = MOVIE_THEMES.single { it.key == key }
    private fun movie(year: Int? = null, minutes: Int? = null) =
        plexItem("1").copy(year = year, durationMs = minutes?.let { it * 60_000L })

    @Test
    fun keysAndTitlesAreUnique() {
        assertEquals(MOVIE_THEMES.size, MOVIE_THEMES.map { it.key }.toSet().size)
        assertEquals(MOVIE_THEMES.size, MOVIE_THEMES.map { it.title }.toSet().size)
    }

    @Test
    fun yearsAreCheckedAgainInCasePlexIgnoresTheDecade() {
        val action = theme("90s-action")
        assertEquals(1990, action.decade)
        assertTrue(action.accepts(movie(1990)) && action.accepts(movie(1999)))
        assertFalse(action.accepts(movie(2000)) || action.accepts(movie(1989)) || action.accepts(movie(null)))
        assertNull(theme("black-and-white").decade)
        assertFalse(theme("black-and-white").accepts(movie(null)))
    }

    @Test
    fun lengthThemesLeaveOutUnknownLengthsAndShorts() {
        val short = theme("short")
        assertTrue(short.accepts(movie(minutes = 89)))
        assertFalse(short.accepts(movie(minutes = 90)) || short.accepts(movie(minutes = 7)) || short.accepts(movie()))
        assertTrue(theme("epic").accepts(movie(minutes = 150)))
        assertFalse(theme("epic").accepts(movie(minutes = 149)))
    }

    @Test
    fun familyFunNeedsAFamilyRating() {
        val family = theme("family-fun")
        for (rating in listOf("G", "PG", "gb/U", "TV-Y7")) assertTrue(rating, family.accepts(movie(), rating))
        for (rating in listOf("R", "PG-13", "gb/18", "", null)) assertFalse("$rating", family.accepts(movie(), rating))
    }

    @Test
    fun christmasLooksAtTitlesAndSummaries() {
        val christmas = theme("christmas")
        assertTrue(christmas.accepts(movie().copy(title = "A christmas tale")))
        assertTrue(christmas.accepts(movie().copy(summary = "Santa Claus loses his sled.")))
        assertFalse(christmas.accepts(movie()))
    }

    @Test
    fun seasonalCollectionsHaveOneMonth() {
        assertEquals(Month.DECEMBER, collectionMonth("Hallmark Holiday"))
        assertEquals(Month.DECEMBER, collectionMonth("Christmas Classics"))
        assertEquals(Month.OCTOBER, collectionMonth("Halloween Collection"))
        assertNull(collectionMonth("Heist Movies"))
    }
}
