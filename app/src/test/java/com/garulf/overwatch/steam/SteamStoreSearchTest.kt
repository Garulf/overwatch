package com.garulf.overwatch.steam

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SteamStoreSearchTest {
    private val server = MockWebServer()
    private lateinit var search: SteamStoreSearch

    @Before
    fun setUp() {
        server.start()
        search = SteamStoreSearch({ OkHttpClient() }, base = server.url("/"))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/steam/$name")).readText()

    @Test
    fun parsesItems() = runTest {
        server.enqueue(MockResponse().setBody(fixture("store-search-hades.json")))
        assertEquals(
            listOf(StoreSearchItem("app", 1145360, "Hades"), StoreSearchItem("app", 1145350, "Hades II")),
            search.search("Hades"),
        )
    }

    @Test
    fun queryCarriesOnlyTheTitleAndLocale() = runTest {
        server.enqueue(MockResponse().setBody(fixture("store-search-empty.json")))
        search.search("Half-Life: Alyx")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        val url = request.requestUrl!!
        assertEquals("/api/storesearch/", url.encodedPath)
        assertEquals(
            mapOf("term" to "Half-Life: Alyx", "cc" to "us", "l" to "en"),
            url.queryParameterNames.associateWith { url.queryParameter(it) },
        )
        assertNull(request.getHeader("Cookie"))
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun noHitsIsAnEmptyList() = runTest {
        server.enqueue(MockResponse().setBody(fixture("store-search-empty.json")))
        assertEquals(emptyList<StoreSearchItem>(), search.search("Nothing"))
    }

    @Test
    fun serverErrorIsNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(search.search("Hades"))
    }

    @Test
    fun rateLimitIsNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        assertNull(search.search("Hades"))
    }

    @Test
    fun garbledBodyIsNull() = runTest {
        server.enqueue(MockResponse().setBody("<html>nope</html>"))
        assertNull(search.search("Hades"))
    }

    @Test
    fun unreachableIsNull() = runTest {
        server.shutdown()
        assertNull(search.search("Hades"))
    }
}
