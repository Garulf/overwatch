package com.garulf.overwatch.web

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.seasonItem
import com.garulf.overwatch.plex.ui.showItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.key
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PhoneLibraryTest {
    private var active = true
    private var blocked = false
    private var leaveBeforePlay = false
    private val played = mutableListOf<SearchResult>()
    private val fetched = mutableListOf<String>()
    private val episode = SearchResult.Media(episodeItem("20", 1, 1))
    private val movie = SearchResult.Media(plexItem().copy(thumb = "private", viewOffsetMs = 1234))
    private var movies = listOf(movie)
    private val library = PhoneLibrary(
        titles = { shelf ->
            if (leaveBeforePlay) active = false
            when (shelf) {
                Shelf.APP -> (1..60).map { SearchResult.App(LaunchableApp("test$it", "main", "App $it", true)) }
                Shelf.SHOW -> listOf(SearchResult.Media(showItem()))
                Shelf.MOVIE -> movies
                else -> emptyList()
            }
        },
        children = { key ->
            fetched += key
            when (key) {
                "5" -> listOf(SearchResult.Media(seasonItem("11", 1)))
                "11" -> listOf(episode)
                else -> error("Unexpected parent")
            }
        },
        thumbnail = { "image" },
        play = { played.add(it) },
    )
    private val remote = PhoneRemote(
        OWNER_PROFILE, { active }, { blocked }, { null }, { emptyList() }, {}, library = library,
    )

    private suspend fun request(action: String, shelf: String, key: String = "", extra: JsonObjectBuilder.() -> Unit = {}) =
        remote.handle(buildJsonObject {
            put("action", action)
            put("person", OWNER_PROFILE.value)
            put("shelf", shelf)
            put("key", key)
            extra()
        })

    @Test fun boundsPagesAndFiltersBeforePaging() = runTest {
        val page = request("browse", "APP") {
            put("text", "APP 1")
            put("offset", 1)
            put("limit", 3)
        }!!
        assertEquals(11, page.getValue("total").jsonPrimitive.int)
        val items = page.getValue("items").jsonArray
        assertEquals(3, items.size)
        assertEquals("App 10", items.first().jsonObject.getValue("title").jsonPrimitive.content)
        assertNull(request("browse", "APP") { put("limit", 49) })
        assertNull(request("browse", "APP") { put("offset", -1) })
        assertNull(request("browse", "UNKNOWN"))
        assertNull(request("browse", "APP") { put("person", "other") })
    }

    @Test fun onlyServesArtworkForBrowsedItemsAndRechecksBeforePlayback() = runTest {
        assertNull(request("art", "MOVIE", movie.key))
        val page = request("browse", "MOVIE")!!
        assertFalse(page.toString().contains("private"))
        assertTrue(page["items"]!!.jsonArray.single().jsonObject["resume"]!!.jsonPrimitive.boolean)
        assertNotNull(request("art", "MOVIE", movie.key))
        assertNotNull(request("play", "MOVIE", movie.key))
        movies = emptyList()
        assertNull(request("play", "MOVIE", movie.key))
        assertEquals(listOf(movie), played)
    }

    @Test fun validatesTheShowAndSeasonBeforeRequestingEpisodes() = runTest {
        assertNull(request("play", "EPISODE", episode.key) { put("show", "plex:other") })
        assertTrue(fetched.isEmpty())
        assertNull(request("play", "EPISODE", episode.key) {
            put("show", "plex:5")
            put("season", "plex:other")
        })
        assertEquals(listOf("5"), fetched)
        assertNotNull(request("play", "EPISODE", episode.key) {
            put("show", "plex:5")
            put("season", "plex:11")
        })
        assertEquals(listOf(episode), played)
    }

    @Test fun rejectsBlockedStaleAndForgedLaunches() = runTest {
        assertNull(request("play", "APP", "app:missing"))
        assertNull(request("play", "SHOW", "plex:5"))
        blocked = true
        assertNull(request("play", "MOVIE", movie.key))
        blocked = false
        leaveBeforePlay = true
        assertNull(request("play", "MOVIE", movie.key))
        assertTrue(played.isEmpty())
    }
}
