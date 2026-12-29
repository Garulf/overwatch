package com.garulf.overwatch.home.themes

import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexServerClient
import com.garulf.overwatch.plex.plexItem
import java.io.IOException
import java.time.Month
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private data class FakeMovie(val key: Int, val genre: String, val year: Int = 2015, val views: Int = 0)

class ThemeChooserTest {
    private var movies = emptyList<FakeMovie>()
    private var collections = emptyMap<String, List<Int>>()
    private var failing = false
    private var dropsAt: String? = null

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
        }
        start()
    }
    private val client = PlexServerClient(
        OkHttpClient(), server.url("/").toString(), "viewer",
        { PlexHeaders("overwatch-test", "1", "14", "TV") },
    )

    @After
    fun tearDown() = server.shutdown()

    private fun genres() = movies.map { it.genre }.distinct()

    private fun answer(request: RecordedRequest): MockResponse {
        if (failing) return MockResponse().setResponseCode(500)
        val url = request.requestUrl!!
        val path = url.encodedPath
        if (dropsAt?.let(path::endsWith) == true) return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
        val body = when {
            path == "/library/sections" -> """"Directory":[{"key":"1","type":"movie","title":"Movies"}]"""
            path.endsWith("/genre") ->
                genres().mapIndexed { index, name -> """{"key":"${index + 1}","title":"$name"}""" }.joinToString(",", """"Directory":[""", "]")
            path.endsWith("/all") -> {
                val wanted = url.queryParameter("genre")!!.split(",").map { genres()[it.toInt() - 1] }
                items(movies.filter { it.genre in wanted })
            }
            path.endsWith("/collections") -> collections.entries.withIndex().joinToString(",", """"Metadata":[""", "]") { (index, entry) ->
                """{"type":"collection","ratingKey":"${index + 1}","title":"${entry.key}","childCount":${entry.value.size}}"""
            }
            path.startsWith("/library/collections/") -> {
                val keys = collections.values.toList()[path.split("/")[3].toInt() - 1]
                items(keys.map { FakeMovie(it, "") })
            }
            else -> return MockResponse().setResponseCode(404)
        }
        return MockResponse().setBody("""{"MediaContainer":{$body}}""")
    }

    private fun items(entries: List<FakeMovie>) = entries.joinToString(",", """"Metadata":[""", "]") {
        """{"ratingKey":"${it.key}","type":"movie","title":"M${it.key}","year":${it.year},"viewCount":${it.views},"contentRating":"R"}"""
    }

    private fun genre(name: String, from: Int, count: Int = 20, year: Int = 2015) =
        (from until from + count).map { FakeMovie(it, name, year) }

    private fun choose(
        hour: Long = 1,
        month: Month = Month.MARCH,
        previous: Set<ThemedRowId> = emptySet(),
        options: ThemeOptions = ThemeOptions(),
        library: List<PlexItem> = emptyList(),
    ) = runBlocking { client.chooseThemedRows(ThemeRequest(options, hour, month, "owner", previous, library)) }

    private fun List<ThemedRow>.titles() = map { it.id.heading }.toSet()

    @Test
    fun twoThemesAndOneCollectionShareNoMovie() {
        movies = genre("War", 100) + genre("Western", 200) + genre("Crime", 300)
        collections = mapOf("Heists" to (100..110).toList(), "Road trips" to (900..910).toList())
        for (hour in 1L..12L) {
            val rows = choose(hour)
            assertEquals(3, rows.size)
            assertEquals(1, rows.count { it.subject is RowSubject.Collection })
            val shown = rows.flatMap { row -> row.movies.map { it.ratingKey } }
            assertEquals(shown.size, shown.toSet().size)
            assertTrue(rows.all { it.movies.size <= ROW_MOVIES })
        }
    }

    @Test
    fun eachSideFillsInForTheOther() {
        movies = genre("War", 100) + genre("Western", 200) + genre("Crime", 300)
        assertEquals(setOf("War stories", "Westerns", "Crime stories"), choose().titles())
        movies = emptyList()
        collections = (1..4).associate { "Set $it" to (it * 10..it * 10 + 5).toList() }
        assertEquals(3, choose().size)
    }

    @Test
    fun smallThemesSmallCollectionsAndCommercialsAreSkipped() {
        movies = genre("War", 100, count = 7) + genre("Western", 200, count = 8)
        collections = mapOf("Trilogy" to listOf(1, 2, 3), "Commercials" to (21..29).toList(), "Quartet" to listOf(4, 5, 6, 7))
        assertEquals(setOf("Westerns", "Quartet"), choose().titles())
    }

    @Test
    fun rowsFromTheHourBeforeOnlyFillGaps() {
        movies = listOf("War", "Western", "Crime", "Fantasy", "Mystery", "Adventure").flatMapIndexed { index, name -> genre(name, index * 100 + 100) }
        val first = choose(hour = 1).map { it.id }.toSet()
        val second = choose(hour = 2, previous = first).map { it.id }.toSet()
        assertEquals(5, (first + second).size)
        movies = genre("War", 100) + genre("Western", 200)
        val all = choose(hour = 1).map { it.id }.toSet()
        assertEquals(all, choose(hour = 2, previous = all).map { it.id }.toSet())
    }

    @Test
    fun theSameHourGivesTheSameRows() {
        movies = genre("War", 100, 40) + genre("Western", 200, 40) + genre("Crime", 300, 40)
        fun shown() = choose(hour = 7).map { row -> row.id to row.movies.map { it.ratingKey } }
        assertEquals(shown(), shown())
    }

    @Test
    fun seasonalRowsKeepToTheirMonth() {
        movies = genre("Horror", 100)
        collections = mapOf("Hallmark Holiday" to (1..9).toList())
        assertTrue(choose(month = Month.MARCH).isEmpty())
        assertEquals(setOf("Halloween"), choose(month = Month.OCTOBER).titles())
        assertEquals(setOf("Hallmark Holiday"), choose(month = Month.DECEMBER).titles())
    }

    @Test
    fun unwatchedMoviesComeFirst() {
        movies = (1..10).map { FakeMovie(it, "War", views = if (it <= 4) 1 else 0) }
        val row = choose().single()
        assertEquals((5..10).map { "$it" }.toSet(), row.movies.take(6).map { it.ratingKey }.toSet())
        assertEquals(10, row.movies.size)
    }

    @Test
    fun lengthThemesComeFromTheCachedLibrary() {
        val library = (1..30).map { plexItem("$it").copy(durationMs = 80 * 60_000L) }
        val row = choose(library = library).single()
        assertEquals("Under 90 minutes", row.id.heading)
        assertEquals(ROW_MOVIES, row.movies.size)
        assertEquals(30, runBlocking { client.allMoviesFor(row.subject, library) }.size)
    }

    @Test
    fun switchesTurnEitherKindOff() {
        movies = genre("War", 100)
        collections = mapOf("Heists" to (1..9).toList())
        assertEquals(setOf("Heists"), choose(options = ThemeOptions(themes = false)).titles())
        assertEquals(setOf("War stories"), choose(options = ThemeOptions(collections = false)).titles())
    }

    @Test
    fun commercialClipsNeverShowUpInATheme() {
        movies = genre("War", 100, count = 12)
        collections = mapOf("Commercials" to listOf(100, 101, 102))
        assertEquals((103..111).map { "$it" }.toSet(), choose().single().movies.map { it.ratingKey }.toSet())
    }

    @Test
    fun losingTheServerHalfwayIsAFailureToo() {
        movies = genre("War", 100)
        val library = (1..30).map { plexItem("$it").copy(durationMs = 80 * 60_000L) }
        for (path in listOf("/genre", "/all", "/collections")) {
            dropsAt = path
            try {
                choose(library = library)
                fail("The connection dropped at $path")
            } catch (_: IOException) {
            }
        }
    }

    @Test
    fun anUnreachableServerIsAFailureNotAnEmptyHome() {
        failing = true
        for (options in listOf(ThemeOptions(), ThemeOptions(themes = false))) {
            try {
                choose(options = options)
                fail("Plex didn't answer")
            } catch (_: IOException) {
            }
        }
        assertFalse(ThemeOptions(themes = false, collections = false).any)
    }
}
