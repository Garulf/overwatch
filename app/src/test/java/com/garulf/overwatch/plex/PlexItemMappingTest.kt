package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlexItemMappingTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/plex/$name")).readText()

    @Test
    fun secondsBecomeMillis() {
        val item = parsePlexItems(fixture("movies-page-0.json")).first()
        assertEquals(1_700_000_000_000L, item.addedAt)
    }

    @Test
    fun parsesItemWithMissingOptionalFields() {
        val item = parsePlexItems(fixture("item-sparse.json")).single()
        assertEquals("900", item.ratingKey)
        assertEquals(PlexKind.MOVIE, item.kind)
        assertEquals("plex:900", item.itemKey)
        assertNull(item.year)
        assertNull(item.summary)
        assertNull(item.thumb)
        assertNull(item.addedAt)
        assertNull(item.resolution)
        assertEquals(0L, item.viewOffsetMs)
        assertEquals(0, item.viewCount)
    }

    @Test
    fun episodeFieldsMapped() {
        val episodes = parsePlexItems(fixture("season-children.json"))
        val second = episodes[1]
        assertEquals(PlexKind.EPISODE, second.kind)
        assertEquals("Delta Show", second.grandparentTitle)
        assertEquals("201", second.grandparentRatingKey)
        assertEquals("211", second.parentRatingKey)
        assertEquals(1, second.parentIndex)
        assertEquals(2, second.index)
        assertEquals(900_000L, second.viewOffsetMs)
        assertEquals(1_700_002_000_000L, second.lastViewedAt)
        assertEquals(1, episodes[0].viewCount)
    }

    @Test
    fun unknownTypeSkipped() {
        val body = """{"MediaContainer":{"Metadata":[
            {"ratingKey":"1","type":"clip","title":"Trailer"},
            {"ratingKey":"2","type":"movie","title":"Kept"}]}}"""
        assertEquals(listOf("2"), parsePlexItems(body).map { it.ratingKey })
    }

    @Test
    fun hubShapeParsesLikeFlat() {
        assertEquals(
            parsePlexItems(fixture("continue-items.json")),
            parsePlexItems(fixture("continue-hubs.json")),
        )
    }
}
