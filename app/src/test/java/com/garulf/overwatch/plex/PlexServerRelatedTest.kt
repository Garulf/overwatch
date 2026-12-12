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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlexServerRelatedTest {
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
        client = PlexServerClient(
            http = OkHttpClient(),
            baseUri = server.url("/").toString().trimEnd('/'),
            token = token,
            headers = { PlexHeaders("00000000-0000-4000-8000-000000000000", "0.1.0", "14", "Test TV") },
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/plex/$name")).readText()

    private fun ok(body: String) = MockResponse().setResponseCode(200).setBody(body)

    private fun path(request: RecordedRequest) = request.requestUrl!!.encodedPath

    @Test
    fun cancellingAStalledCallReturnsWithoutWaitingForTheServer() {
        route = { MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE) }
        val started = System.nanoTime()
        val result = kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(300) { client.relatedHubs("7") } }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(null, result)
        assertTrue("took $elapsedMs ms", elapsedMs < 3_000)
    }

    @Test
    fun relatedUsesTheOfficialPathWithACount() = runTest {
        route = { ok(fixture("related-hubs.json")) }
        val hubs = client.relatedHubs("58683")
        assertEquals(2, hubs.size)
        val url = recorded.single().requestUrl!!
        assertEquals("/hubs/metadata/58683/related", url.encodedPath)
        assertEquals("12", url.queryParameter("count"))
        assertEquals(token, recorded.single().getHeader("X-Plex-Token"))
    }

    @Test
    fun relatedFallsBackToTheLibraryPathOn404() = runTest {
        route = { if (path(it).startsWith("/library/")) ok(fixture("related-hubs.json")) else MockResponse().setResponseCode(404) }
        val hubs = client.relatedHubs("58683")
        assertEquals(listOf("/hubs/metadata/58683/related", "/library/metadata/58683/related"), recorded.map(::path))
        assertEquals("movie.similar", hubs.first().identifier)
    }

    @Test
    fun relatedIsEmptyWhenNeitherPathExists() = runTest {
        assertTrue(client.relatedHubs("1").isEmpty())
    }

    @Test
    fun hubItemsFetchTheHubKeyOnThisServer() = runTest {
        route = { ok(fixture("hub-items.json")) }
        val items = client.hubItems("/library/metadata/38,39,40")
        assertEquals(listOf("38", "39", "40"), items.map { it.ratingKey })
        assertEquals("/library/metadata/38,39,40", path(recorded.single()))
        assertEquals(token, recorded.single().getHeader("X-Plex-Token"))
    }

    @Test
    fun hubItemsKeepTheKeysQuery() = runTest {
        route = { ok(fixture("hub-items.json")) }
        client.hubItems("/library/sections/1/all?director=252&sort=audienceRating:desc")
        val url = recorded.single().requestUrl!!
        assertEquals("/library/sections/1/all", url.encodedPath)
        assertEquals("252", url.queryParameter("director"))
    }

    @Test
    fun hubItemsNeverLeaveTheServer() = runTest {
        route = { ok(fixture("hub-items.json")) }
        assertTrue(client.hubItems("https://example.invalid/library/metadata/1").isEmpty())
        assertTrue(client.hubItems("//example.invalid/library/metadata/1").isEmpty())
        assertTrue(client.hubItems("library/metadata/1").isEmpty())
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun sectionFilteredSendsTheFilterAndType() = runTest {
        route = { ok(fixture("hub-items.json")) }
        val items = client.sectionFiltered("1", "collection=44", PlexKind.MOVIE)
        assertEquals(3, items.size)
        val request = recorded.single()
        assertEquals("/library/sections/1/all", path(request))
        assertEquals("44", request.requestUrl!!.queryParameter("collection"))
        assertEquals("1", request.requestUrl!!.queryParameter("type"))
        assertEquals("$FILTERED_PAGE_SIZE", request.getHeader("X-Plex-Container-Size"))
    }
}
