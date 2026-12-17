package com.garulf.overwatch.plex

import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlexBrowserTest {
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val responses = ConcurrentLinkedQueue<MockResponse>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return responses.poll() ?: MockResponse().setResponseCode(404)
            }
        }
        start()
    }
    private val viewer = "selected-home-viewer"
    private val client = PlexServerClient(
        OkHttpClient(), server.url("/").toString(), viewer,
        { PlexHeaders("overwatch-test", "1", "14", "TV") },
    )

    @After
    fun tearDown() {
        server.shutdown()
        requests.forEach {
            assertEquals(viewer, it.getHeader("X-Plex-Token"))
            assertFalse(it.requestLine.contains(viewer))
        }
    }

    private fun container(fields: String) {
        responses.add(MockResponse().setBody("""{"MediaContainer":{$fields}}"""))
    }

    private fun sections() = container(
        """"Directory":[{"key":"1","type":"movie","title":"Movies"},
            {"key":"2","type":"show","title":"Shows"},
            {"key":"3","type":"movie","title":"Films"},
            {"key":"../other","type":"movie"},{"key":"0","type":"show"}]""",
    )

    private fun paths() = requests.map { it.requestUrl!!.encodedPath }

    @Test
    fun tvDiscoveryKeepsShowsAndEpisodesFromTheSelectedSection() = runBlocking {
        sections()
        val show = """{"ratingKey":"20","type":"show","librarySectionID":2}"""
        container(
            """"Hub":[
                {"title":"Continue Watching","Metadata":[$show]},
                {"title":"Resume","hubIdentifier":"tv.inProgress","Metadata":[$show]},
                {"title":"Next","hubIdentifier":"tv.onDeck","Metadata":[$show]},
                {"title":"Continue","hubIdentifier":"tv.continueWatching","Metadata":[$show]},
                {"title":"No TV","Metadata":[{"ratingKey":"1","type":"movie"}]},
                {"title":"For you","hubIdentifier":"tv.recommended","Metadata":[
                    $show, $show, {"ratingKey":"21","type":"episode"},
                    {"ratingKey":"22","type":"show","librarySectionID":"3"},
                    {"ratingKey":"23","type":"season"},{"ratingKey":"24","type":"movie"},
                    {"ratingKey":"../25","type":"show"},{"type":"show"}]},
                {"title":"Duplicate","hubIdentifier":"tv.recommended","Metadata":[$show]}
            ]""",
        )
        val discovery = client.discover(PlexKind.SHOW)
        assertEquals(listOf("2"), discovery.sections.map { it.key })
        val shelf = discovery.shelves.single()
        assertEquals("For you", shelf.title)
        assertEquals(listOf("20", "21"), shelf.items.map { it.ratingKey })
        assertEquals(listOf("/library/sections", "/hubs/sections/2"), paths())
        assertEquals("24", requests.last().requestUrl!!.queryParameter("count"))
    }

    @Test
    fun aMissingMovieHubDoesNotHideTheNextMovieSectionOrRequestTvHubs() = runBlocking {
        sections()
        responses.add(MockResponse().setResponseCode(404))
        val movies = (1..30).joinToString(",") { """{"ratingKey":"$it","type":"movie"}""" }
        container(""""Hub":[{"title":"New","Metadata":[$movies]}]""")
        val discovery = client.discover(PlexKind.MOVIE)
        assertEquals(listOf("1", "3"), discovery.sections.map { it.key })
        assertEquals("Films · New", discovery.shelves.single().title)
        assertEquals((1..24).map { it.toString() }, discovery.shelves.single().items.map { it.ratingKey })
        assertEquals(listOf("/library/sections", "/hubs/sections/1", "/hubs/sections/3"), paths())
    }

    @Test
    fun aRejectedViewerTokenPropagatesToTheRepositoryForRecovery() = runBlocking {
        sections()
        responses.add(MockResponse().setResponseCode(401))
        try {
            client.discover(PlexKind.MOVIE)
            fail("Plex rejected the viewer token")
        } catch (_: PlexUnauthorizedException) {
            assertEquals(listOf("/library/sections", "/hubs/sections/1"), paths())
        }
    }

    @Test
    fun collectionsPageThroughTheRequestedLibrariesAndIgnoreBadKeysAndForeignArt() = runBlocking {
        sections()
        container(
            """"totalSize":5,"Metadata":[
                {"type":"collection","title":"No key"},
                {"type":"collection","ratingKey":"12","title":"Westerns","thumb":"/library/metadata/12/thumb"}]""",
        )
        container(
            """"totalSize":5,"Metadata":[
                {"type":"collection","ratingKey":"../8","title":"Invalid"},
                {"type":"movie","ratingKey":"8","title":"A movie"},
                {"type":"collection","ratingKey":"9","title":"   "}]""",
        )
        container(
            """"Metadata":[
                {"type":"collection","ratingKey":"13","title":"action","thumb":"https://example.org/thumb"},
                {"type":"collection","ratingKey":"12","title":"Duplicate"}]""",
        )
        assertEquals(
            listOf(
                PlexCollection("13", "action", null, "Films"),
                PlexCollection("12", "Westerns", "/library/metadata/12/thumb", "Movies"),
            ),
            client.collections(PlexKind.MOVIE),
        )
        val first = "/library/sections/1/collections"
        assertEquals(listOf("/library/sections", first, first, "/library/sections/3/collections"), paths())
        assertEquals(listOf("0", "2", "0"), requests.drop(1).map { it.getHeader("X-Plex-Container-Start") })
        requests.drop(1).forEach { assertEquals("100", it.getHeader("X-Plex-Container-Size")) }
    }

    @Test
    fun collectionItemsStopOnRepeatedPagesAndKeepOnlyPlayableTvEntries() = runBlocking {
        val first = """"totalSize":9,"Metadata":[
            {"type":"show","ratingKey":"1"},{"type":"season","ratingKey":"2"},{"type":"movie","ratingKey":"3"}]"""
        val second = """"totalSize":9,"Metadata":[
            {"type":"episode","ratingKey":"4"},{"type":"episode","ratingKey":"0"},{"type":"show","ratingKey":"1"}]"""
        container(first)
        container(second)
        container(second)
        assertEquals(listOf("1", "4"), client.collectionTitles("45", PlexKind.SHOW).map { it.ratingKey })
        assertEquals(List(3) { "/library/collections/45/items" }, paths())
        assertEquals(listOf("0", "3", "6"), requests.map { it.getHeader("X-Plex-Container-Start") })
    }

    @Test
    fun unreadableCollectionPagesFailInsteadOfReturningPartialResults() = runBlocking {
        container(""""totalSize":2,"Metadata":[{"type":"movie","ratingKey":"12"}]""")
        responses.add(MockResponse().setBody("{"))
        try {
            client.collectionTitles("45", PlexKind.MOVIE)
            fail("Expected collection fetch to fail")
        } catch (_: IOException) {
            assertEquals(List(2) { "/library/collections/45/items" }, paths())
        }
    }

    @Test
    fun invalidCollectionKeysNeverReachTheServer() = runBlocking {
        for (key in listOf("", " ", "0", "-5", "3/../4", "https://example.org/1")) {
            assertTrue(client.collectionTitles(key, PlexKind.MOVIE).isEmpty())
        }
        assertTrue(requests.isEmpty())
    }
}
