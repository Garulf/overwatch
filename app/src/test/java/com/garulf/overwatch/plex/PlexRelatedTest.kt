package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexRelatedTest {
    private fun hub(identifier: String, title: String = identifier, vararg keys: String) =
        PlexHub(identifier, title, key = null, items = keys.map { plexItem(it) })

    @Test
    fun prefixStopsAtTheFirstNumericSegment() {
        assertEquals("movie.by.actor.or.director", hubPrefix("movie.by.actor.or.director.1.252"))
        assertEquals("movie.similar", hubPrefix("movie.similar"))
        assertEquals("movie.genre", hubPrefix("movie.genre.1.176"))
    }

    @Test
    fun similarMatchedOnThePrefix() {
        assertTrue(isSimilarHub(hub("movie.similar")))
        assertTrue(isSimilarHub(hub("show.similar.3")))
        assertFalse(isSimilarHub(hub("movie.similar.actor")))
    }

    @Test
    fun similarComesFirstAndAtMostTwoOthers() {
        val picked = pickRelatedHubs(
            listOf(
                hub("movie.by.actor.or.director.1.252", "Top Movies by Ben Stiller"),
                hub("movie.genre.1.176", "Comedy"),
                hub("movie.similar", "Related Movies"),
                hub("movie.topunwatched.1", "Unwatched"),
            ),
        )
        assertEquals(listOf("movie.similar", "movie.by.actor.or.director.1.252", "movie.genre.1.176"), picked.map { it.identifier })
    }

    @Test
    fun rowsRetitleTheSimilarHubAndDropTheItemItself() {
        val rows = relatedRows(
            listOf(hub("movie.similar", "Related Movies", "7", "8", "9"), hub("movie.genre.1.2", "Comedy", "7")),
            ratingKey = "7",
        )
        assertEquals(listOf(RelatedRow(MORE_LIKE_THIS, listOf(plexItem("8"), plexItem("9")))), rows)
    }

    @Test
    fun rowsAreCapped() {
        val keys = (1..20).map { "$it" }.toTypedArray()
        assertEquals(RELATED_COUNT, relatedRows(listOf(hub("movie.similar", "x", *keys)), "0").single().items.size)
    }

    @Test
    fun parsedHubsKeepIdentifiersAndKeys() {
        val hubs = parseHubs(checkNotNull(javaClass.getResource("/plex/related-hubs.json")).readText())
        assertEquals(listOf("movie.similar", "movie.by.actor.or.director.1.252"), hubs.map { it.identifier })
        assertEquals(listOf("146", "37"), hubs[0].items.map { it.ratingKey })
        assertTrue(hubs[1].items.isEmpty())
        assertEquals("/library/metadata/38,39,40", hubs[1].key)
    }
}
