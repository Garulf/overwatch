package com.garulf.overwatch.plex

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlexGenresTest {
    private val requests = mutableListOf<RecordedRequest>()
    private val answers = mutableMapOf<String, MockResponse>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(requests) {
                requests += request
                val url = request.requestUrl!!
                val genre = url.queryParameter("genre")
                answers[url.encodedPath + genre?.let { "?$it" }.orEmpty()] ?: MockResponse().setResponseCode(404)
            }
        }
        start()
    }
    private val client = PlexServerClient(
        OkHttpClient(), server.url("/").toString(), "viewer",
        { PlexHeaders("overwatch-test", "1", "14", "TV") },
    )

    @After
    fun tearDown() = server.shutdown()

    private fun answer(path: String, fields: String) {
        answers[path] = MockResponse().setBody("""{"MediaContainer":{$fields}}""")
    }

    private fun movies(vararg entries: String) = """"Metadata":[${entries.joinToString(",")}]"""

    private fun movie(key: String, rating: Double) =
        """{"ratingKey":"$key","type":"movie","year":1994,"audienceRating":$rating,"contentRating":"PG"}"""

    private fun libraries() {
        answer(
            "/library/sections",
            """"Directory":[{"key":"1","type":"movie","title":"Movies"},{"key":"2","type":"show","title":"Shows"},
                {"key":"3","type":"movie","title":"Films"}]""",
        )
        answer("/library/sections/1/genre", """"Directory":[{"key":"10","title":"Sci-Fi"},{"key":"11","title":"Comedy"}]""")
        answer("/library/sections/3/genre", """"Directory":[{"key":"30","title":"Science Fiction"},{"key":"../9","title":"Bad"}]""")
    }

    private fun sciFi(limit: Int = 200, decade: Int? = null) = runBlocking {
        client.moviesByGenre(client.genreSections(), listOf(setOf("Science Fiction", "Sci-Fi")), decade, limit)
    }

    @Test
    fun everyLibraryUsesItsOwnGenreNameAndTheBestRatedMovieComesFirst() {
        libraries()
        answer("/library/sections/1/all?10", movies(movie("1", 6.5), movie("2", 5.0)))
        answer("/library/sections/3/all?30", movies(movie("3", 9.1), """{"ratingKey":"4","type":"show"}"""))
        val found = sciFi(decade = 1990)
        assertEquals(listOf("3", "1", "2"), found.map { it.item.ratingKey })
        assertEquals(listOf("3", "1", "1"), found.map { it.item.sectionKey })
        assertEquals("PG", found.first().contentRating)
        val query = requests.last().requestUrl!!
        assertEquals("1990", query.queryParameter("decade"))
        assertEquals("audienceRating:desc", query.queryParameter("sort"))
        assertEquals("1", query.queryParameter("type"))
    }

    @Test
    fun aMovieNeedsAGenreFromEverySet() = runBlocking {
        libraries()
        answer("/library/sections/1/all?10", movies(movie("1", 6.0), movie("2", 5.0)))
        answer("/library/sections/1/all?11", movies(movie("2", 5.0), movie("5", 8.0)))
        val found = client.moviesByGenre(client.genreSections(), listOf(setOf("Sci-Fi"), setOf("Comedy")), null, 200)
        assertEquals(listOf("2"), found.map { it.item.ratingKey })
        assertTrue(requests.none { it.requestUrl!!.encodedPath == "/library/sections/3/all" })
        assertNull(requests.last().requestUrl!!.queryParameter("decade"))
    }

    @Test
    fun aLibraryThatFailsDoesNotCostTheOther() {
        libraries()
        answers["/library/sections/1/all?10"] = MockResponse().setResponseCode(500)
        answer("/library/sections/3/all?30", movies(movie("3", 9.1)))
        assertEquals(listOf("3"), sciFi().map { it.item.ratingKey })
    }

    @Test
    fun theLimitStopsReadingMorePages() {
        libraries()
        answers.remove("/library/sections/3/genre")
        answer("/library/sections/1/all?10", """"totalSize":500,${movies(movie("1", 6.0), movie("2", 5.0), movie("6", 4.0))}""")
        assertEquals(listOf("1", "2"), sciFi(limit = 2).map { it.item.ratingKey })
        assertEquals(1, requests.count { it.requestUrl!!.encodedPath == "/library/sections/1/all" })
    }

    @Test
    fun aRejectedTokenReachesTheRepository() {
        libraries()
        answers["/library/sections/1/all?10"] = MockResponse().setResponseCode(401)
        try {
            sciFi()
            fail("Plex rejected the token")
        } catch (_: PlexUnauthorizedException) {
        }
    }
}
