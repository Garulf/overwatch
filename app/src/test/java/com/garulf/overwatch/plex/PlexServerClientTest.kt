package com.garulf.overwatch.plex

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlexServerClientTest {
    private val token = "test-server-token"
    private val server = MockWebServer()
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()
    private var route: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private lateinit var client: PlexServerClient

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recorded += request
                return route(request)
            }
        }
        server.start()
        client = newClient(pageSize = 2)
    }

    @After
    fun tearDown() {
        try {
            recorded.forEach { assertTokenOnlyInHeader(it) }
        } finally {
            server.shutdown()
        }
    }

    private fun newClient(pageSize: Int) = PlexServerClient(
        http = OkHttpClient(),
        baseUri = server.url("/").toString().trimEnd('/'),
        token = token,
        headers = { PlexHeaders("00000000-0000-4000-8000-000000000000", "0.1.0", "14", "Test TV") },
        pageSize = pageSize,
    )

    private fun assertTokenOnlyInHeader(request: RecordedRequest) {
        assertEquals(token, request.getHeader("X-Plex-Token"))
        assertFalse(request.requestLine, request.requestLine.contains(token))
        assertFalse(request.requestLine, request.requestLine.contains("X-Plex-Token", ignoreCase = true))
    }

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/plex/$name")).readText()

    private fun ok(body: String) = MockResponse().setResponseCode(200).setBody(body)

    private fun path(request: RecordedRequest) = request.requestUrl!!.encodedPath

    @Test
    fun sessionsParsed() = runTest {
        route = { ok(fixture("sessions.json")) }
        val sessions = client.sessions()
        assertEquals(
            listOf(
                PlexSession(1002, "Test Show", 1, 2, 600_000, 1_800_000, "Test TV", false, "/library/metadata/77/art/1", ratingKey = "501"),
                PlexSession(1001, "Test Movie", null, null, 300_000, 7_200_000, "Living Room", true, null, ratingKey = "502"),
            ),
            sessions,
        )
        assertEquals("/status/sessions", path(recorded.single()))
        assertEquals(token, recorded.single().getHeader("X-Plex-Token"))
    }

    @Test
    fun oneUnparseableSessionDoesNotDropTheOthers() = runTest {
        route = {
            ok(
                """{"MediaContainer":{"Metadata":[
                {"type":"movie","title":"No Key","Player":{"state":"playing"}},
                {"ratingKey":"502","type":"movie","title":"Test Movie","viewOffset":300000,"duration":7200000,"User":{"id":"1001"},"Player":{"title":"Living Room","state":"playing"}}
                ]}}""",
            )
        }
        assertEquals(listOf("Test Movie"), client.sessions().map { it.title })
    }

    @Test
    fun tokenOnlyInHeader() = runTest {
        route = { request ->
            when (path(request)) {
                "/library/sections" -> ok(fixture("sections.json"))
                "/library/metadata/101" -> ok(fixture("metadata-movie.json"))
                else -> ok("{}")
            }
        }
        client.sections()
        client.detail("101")
        client.setWatched("101", true)
        client.selectStreams(601, 11, 0)
        assertEquals(4, recorded.size)
        recorded.forEach {
            assertTokenOnlyInHeader(it)
            assertEquals("application/json", it.getHeader("Accept"))
            assertEquals("Overwatch", it.getHeader("X-Plex-Product"))
        }
    }

    @Test
    fun sectionsKeepMovieAndShow() = runTest {
        route = { ok(fixture("sections.json")) }
        val sections = client.sections()
        assertEquals(
            listOf(PlexSection("1", PlexKind.MOVIE, "Movies"), PlexSection("2", PlexKind.SHOW, "TV Shows")),
            sections,
        )
        assertEquals("/library/sections", path(recorded.single()))
    }

    @Test
    fun pagesUntilTotalSize() = runTest {
        route = { request ->
            when (request.getHeader("X-Plex-Container-Start")) {
                "0" -> ok(fixture("movies-page-0.json"))
                "2" -> ok(fixture("movies-page-1.json"))
                else -> MockResponse().setResponseCode(500)
            }
        }
        val items = client.sectionItems(PlexSection("1", PlexKind.MOVIE, "Movies"))
        assertEquals(listOf("101", "102", "103"), items.map { it.ratingKey })
        assertEquals(2, recorded.size)
        assertEquals(listOf("0", "2"), recorded.map { it.getHeader("X-Plex-Container-Start") })
        assertEquals(listOf("2", "2"), recorded.map { it.getHeader("X-Plex-Container-Size") })
        assertEquals("/library/sections/1/all", path(recorded[0]))
        assertEquals("1", recorded[0].requestUrl?.queryParameter("type"))
    }

    @Test
    fun recentlyAddedRequestsSortedEpisodes() = runTest {
        route = { ok(fixture("recent-episodes.json")) }
        val items = client.recentlyAdded(PlexSection("2", PlexKind.SHOW, "TV Shows"))
        val request = recorded.single()
        assertEquals("/library/sections/2/all", path(request))
        assertEquals("4", request.requestUrl?.queryParameter("type"))
        assertEquals("addedAt:desc", request.requestUrl?.queryParameter("sort"))
        assertEquals("0", request.getHeader("X-Plex-Container-Start"))
        assertEquals("100", request.getHeader("X-Plex-Container-Size"))
        assertEquals(listOf("501", "502"), items.map { it.ratingKey })
        assertEquals(listOf(1_700_300_000_000L, 1_700_250_000_000L), items.map { it.addedAt })
        assertEquals(listOf("2", "2"), items.map { it.sectionKey })
    }

    @Test
    fun recentlyAddedRequestsMoviesForMovieSection() = runTest {
        route = { ok(fixture("recent-movies.json")) }
        val items = client.recentlyAdded(PlexSection("1", PlexKind.MOVIE, "Movies"))
        val request = recorded.single()
        assertEquals("/library/sections/1/all", path(request))
        assertEquals("1", request.requestUrl?.queryParameter("type"))
        assertEquals("addedAt:desc", request.requestUrl?.queryParameter("sort"))
        assertEquals("40", request.getHeader("X-Plex-Container-Size"))
        assertEquals(listOf("401", "402"), items.map { it.ratingKey })
    }

    @Test
    fun recentlyPlayedSortsByTheViewersPlayTimeAndSkipsUndatedTitles() = runTest {
        route = {
            ok(
                """{"MediaContainer":{"Metadata":[
                    {"type":"movie","ratingKey":"1","lastViewedAt":123},
                    {"type":"episode","ratingKey":"2","lastViewedAt":789},
                    {"type":"show","ratingKey":"3","lastViewedAt":555},
                    {"type":"movie","ratingKey":"4","viewCount":1},
                    {"type":"movie","ratingKey":"5","lastViewedAt":0},
                    {"type":"movie","ratingKey":"6","lastViewedAt":-1}
                ]}}""",
            )
        }
        val movie = client.recentlyPlayed(PlexSection("10", PlexKind.MOVIE, "Movies")).single()
        val episode = client.recentlyPlayed(PlexSection("11", PlexKind.SHOW, "TV")).single()
        assertEquals("1", movie.ratingKey)
        assertEquals(123_000L, movie.lastViewedAt)
        assertEquals("2", episode.ratingKey)
        assertEquals("11", episode.sectionKey)
        assertEquals(listOf("/library/sections/10/all", "/library/sections/11/all"), recorded.map { path(it) })
        assertEquals(listOf("1", "4"), recorded.map { it.requestUrl?.queryParameter("type") })
        recorded.forEach {
            assertEquals("lastViewedAt:desc", it.requestUrl?.queryParameter("sort"))
            assertEquals("0", it.getHeader("X-Plex-Container-Start"))
            assertEquals("100", it.getHeader("X-Plex-Container-Size"))
        }
    }

    @Test
    fun browsingPreservesPagingAndHandlesMissingOptionalEndpoints() = runTest {
        route = { ok("page") }
        assertEquals("page", client.browse("library/sections/1/collections", mapOf("type" to "1"), pageStart = 100))
        val page = recorded.single()
        assertEquals("/library/sections/1/collections", path(page))
        assertEquals("1", page.requestUrl?.queryParameter("type"))
        assertEquals("100", page.getHeader("X-Plex-Container-Start"))
        assertEquals("100", page.getHeader("X-Plex-Container-Size"))
        route = { MockResponse().setResponseCode(404) }
        assertNull(client.browse("hubs/sections/1", emptyMap()))
        assertNull(recorded.last().getHeader("X-Plex-Container-Start"))
    }

    @Test
    fun unwatchedMoviesRequestsUnwatchedOnly() = runTest {
        route = { ok(fixture("unwatched-movies.json")) }
        val items = client.unwatchedMovies(PlexSection("1", PlexKind.MOVIE, "Movies"))
        val request = recorded.single()
        assertEquals("/library/sections/1/all", path(request))
        assertEquals("1", request.requestUrl?.queryParameter("type"))
        assertEquals("1", request.requestUrl?.queryParameter("unwatched"))
        assertEquals("addedAt:desc", request.requestUrl?.queryParameter("sort"))
        assertEquals("0", request.getHeader("X-Plex-Container-Start"))
        assertEquals("60", request.getHeader("X-Plex-Container-Size"))
        assertEquals(listOf("601", "602"), items.map { it.ratingKey })
    }

    @Test
    fun sectionItemsForShowsUseTypeTwo() = runTest {
        route = { ok(fixture("shows.json")) }
        val items = client.sectionItems(PlexSection("2", PlexKind.SHOW, "TV Shows"))
        assertEquals(listOf("201", "202"), items.map { it.ratingKey })
        assertEquals(6, items[0].leafCount)
        assertEquals(1, items[0].viewedLeafCount)
        assertEquals("2", items[0].sectionKey)
        assertEquals("2", recorded.single().requestUrl?.queryParameter("type"))
    }

    @Test
    fun emptyPageStopsPaging() = runTest {
        route = { ok("""{"MediaContainer":{"totalSize":5,"Metadata":[]}}""") }
        assertTrue(client.sectionItems(PlexSection("1", PlexKind.MOVIE, "Movies")).isEmpty())
        assertEquals(1, recorded.size)
    }

    @Test
    fun childrenParsesSeasons() = runTest {
        route = { ok(fixture("show-children.json")) }
        val seasons = client.children("201")
        assertEquals("/library/metadata/201/children", path(recorded.single()))
        assertEquals("1", recorded.single().requestUrl?.queryParameter("excludeAllLeaves"))
        assertEquals(listOf(PlexKind.SEASON, PlexKind.SEASON), seasons.map { it.kind })
        assertEquals(listOf(1, 2), seasons.map { it.index })
        assertEquals("201", seasons[0].parentRatingKey)
        assertEquals(3, seasons[0].leafCount)
    }

    @Test
    fun anAllEpisodesShortcutDoesNotHideTheSeasons() = runTest {
        route = {
            ok(
                """{"MediaContainer":{"Metadata":[
                {"type":"season","key":"/library/metadata/201/allLeaves","title":"All episodes"},
                {"type":"season","ratingKey":"210","index":0,"title":"Specials"},
                {"type":"season","ratingKey":"211","index":1,"title":"Season 1"}
                ]}}""",
            )
        }
        assertEquals(listOf("210", "211"), client.children("201").map { it.ratingKey })
    }

    @Test
    fun childrenOfASeasonStillReturnEpisodes() = runTest {
        route = { ok(fixture("season-children.json")) }
        val episodes = client.children("211")
        assertTrue(episodes.isNotEmpty())
        assertTrue(episodes.all { it.kind == PlexKind.EPISODE })
    }

    @Test
    fun detailParsesStreams() = runTest {
        route = { ok(fixture("metadata-movie.json")) }
        val detail = checkNotNull(client.detail("101"))
        assertEquals("/library/metadata/101", path(recorded.single()))
        assertNull(recorded.single().requestUrl?.queryParameter("includeOnDeck"))
        assertEquals(601L, detail.partId)
        assertEquals(1, detail.versionCount)
        assertEquals("1080", detail.item.resolution)
        assertEquals(
            listOf(
                PlexStream(11, StreamKind.AUDIO, "English (AC3 5.1)", true),
                PlexStream(12, StreamKind.AUDIO, "French (AAC Stereo)", false),
                PlexStream(13, StreamKind.SUBTITLE, "English (SRT)", false),
            ),
            detail.streams,
        )
        assertNull(detail.onDeck)
        assertNull(detail.clearLogo)
    }

    @Test
    fun detailParsesClearLogo() = runTest {
        route = { ok(fixture("metadata-movie-logo.json")) }
        val detail = checkNotNull(client.detail("101"))
        assertEquals("/library/metadata/101/clearLogo/1700000000", detail.clearLogo)
    }

    @Test
    fun detailIncludesOnDeck() = runTest {
        route = { ok(fixture("metadata-show-ondeck.json")) }
        val detail = checkNotNull(client.detail("201", includeOnDeck = true))
        assertEquals("1", recorded.single().requestUrl?.queryParameter("includeOnDeck"))
        val onDeck = checkNotNull(detail.onDeck)
        assertEquals("302", onDeck.ratingKey)
        assertEquals(PlexKind.EPISODE, onDeck.kind)
        assertEquals(900_000L, onDeck.viewOffsetMs)
        assertTrue(detail.streams.isEmpty())
        assertNull(detail.partId)
    }

    @Test
    fun metadataNotFoundIsNull() = runTest {
        route = { MockResponse().setResponseCode(404) }
        assertNull(client.detail("999"))
    }

    @Test
    fun continueWatchingFlat() = runTest {
        route = { ok(fixture("continue-items.json")) }
        val items = client.continueWatching()
        assertEquals("/hubs/continueWatching/items", path(recorded.single()))
        assertEquals(listOf("101", "303"), items.map { it.ratingKey })
        assertEquals(1_200_000L, items[0].viewOffsetMs)
    }

    @Test
    fun continueWatchingFallsBackToOnDeck() = runTest {
        route = { request ->
            if (path(request) == "/library/onDeck") ok(fixture("continue-items.json"))
            else MockResponse().setResponseCode(404)
        }
        val items = client.continueWatching()
        assertEquals(listOf("/hubs/continueWatching/items", "/library/onDeck"), recorded.map { path(it) })
        assertEquals(2, items.size)
    }

    @Test
    fun continueWatchingHubShape() = runTest {
        route = { ok(fixture("continue-hubs.json")) }
        assertEquals(listOf("101", "303"), client.continueWatching().map { it.ratingKey })
    }

    @Test
    fun setWatchedUsesScrobblePaths() = runTest {
        route = { ok("{}") }
        client.setWatched("101", true)
        client.setWatched("101", false)
        assertEquals(listOf("/:/scrobble", "/:/unscrobble"), recorded.map { path(it) })
        recorded.forEach {
            assertEquals("GET", it.method)
            assertEquals("101", it.requestUrl?.queryParameter("key"))
            assertEquals("com.plexapp.plugins.library", it.requestUrl?.queryParameter("identifier"))
        }
    }

    @Test
    fun selectStreamsPuts() = runTest {
        route = { ok("") }
        client.selectStreams(601, audioStreamId = 11, subtitleStreamId = 0)
        val request = recorded.single()
        assertEquals("PUT", request.method)
        assertEquals("/library/parts/601", path(request))
        assertEquals("allParts=1&audioStreamID=11&subtitleStreamID=0", request.requestUrl?.encodedQuery)
    }

    @Test
    fun selectStreamsTurnsSubtitlesOffWithZero() = runTest {
        route = { ok("") }
        client.selectStreams(601, audioStreamId = null, subtitleStreamId = 0)
        assertEquals("allParts=1&subtitleStreamID=0", recorded.single().requestUrl?.encodedQuery)
    }

    @Test
    fun selectStreamsOmitsUnchangedKinds() = runTest {
        route = { ok("") }
        client.selectStreams(601, audioStreamId = null, subtitleStreamId = 13)
        assertEquals("allParts=1&subtitleStreamID=13", recorded.single().requestUrl?.encodedQuery)
    }

    @Test
    fun unauthorizedThrowsTyped() = runTest {
        route = { MockResponse().setResponseCode(401) }
        assertThrows(PlexUnauthorizedException::class.java) { kotlinx.coroutines.runBlocking { client.sections() } }
    }

    @Test
    fun serverErrorMessageHasNoUrlOrToken() = runTest {
        route = { MockResponse().setResponseCode(500) }
        val error = assertThrows(java.io.IOException::class.java) { kotlinx.coroutines.runBlocking { client.sections() } }
        assertFalse(error.message.orEmpty().contains(token))
        assertFalse(error.message.orEmpty().contains("/library"))
    }
}
