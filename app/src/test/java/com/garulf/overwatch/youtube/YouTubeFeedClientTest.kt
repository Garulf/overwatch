package com.garulf.overwatch.youtube

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class YouTubeFeedClientTest {
    private val server = MockWebServer()
    private lateinit var client: YouTubeFeedClient
    private val ch1 = ChannelId("UC0000000000000000000001")
    private val ch2 = ChannelId("UC0000000000000000000002")

    @Before
    fun setUp() {
        server.start()
        client = YouTubeFeedClient(youtubeHttpClient(), server.url("/"))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun resource(name: String) = javaClass.getResource("/youtube/$name")!!.readText()

    private fun enqueue(body: String = "", code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test
    fun uploadsPlaylistRequested() = runTest {
        enqueue(resource("uploads-ch1.xml"))
        val feed = client.uploads(ch1)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/feeds/videos.xml", request.requestUrl!!.encodedPath)
        assertEquals("playlist_id=UULF0000000000000000000001", request.requestUrl!!.encodedQuery)
        assertNull(request.getHeader("Cookie"))
        assertNull(request.getHeader("Authorization"))
        assertEquals(3, feed.videos.size)
    }

    @Test
    fun notFoundFallsBackToChannelFeed() = runTest {
        enqueue(code = 404)
        enqueue(resource("channel-ch2.xml"))
        val feed = client.uploads(ch2)
        server.takeRequest()
        assertEquals("channel_id=UC0000000000000000000002", server.takeRequest().requestUrl!!.encodedQuery)
        assertEquals(listOf("v0000000004", "v0000000005"), feed.videos.map { it.videoId })
    }

    @Test
    fun bothNotFoundIsNotFound() = runTest {
        enqueue(code = 404)
        enqueue(code = 404)
        assertThrows(YouTubeFeedException.NotFound::class.java) { runBlocking { client.uploads(ch2) } }
    }

    @Test
    fun serverErrorDoesNotFallBack() = runTest {
        enqueue(code = 500)
        val e = assertThrows(YouTubeFeedException.Http::class.java) { runBlocking { client.uploads(ch1) } }
        assertEquals(500, e.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun oversizedBodyRejected() = runTest {
        enqueue("x".repeat(1_048_577))
        assertThrows(YouTubeFeedException.TooLarge::class.java) { runBlocking { client.uploads(ch1) } }
    }

    @Test
    fun htmlBodyIsUnreadable() = runTest {
        enqueue("<html><body>Before you continue</body></html>")
        assertThrows(YouTubeFeedException.Unreadable::class.java) { runBlocking { client.uploads(ch1) } }
    }

    @Test
    fun redirectIsNotFollowedAndFailsTheChannel() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere").toString()))
        enqueue(resource("uploads-ch1.xml"))
        val e = assertThrows(YouTubeFeedException.Http::class.java) { runBlocking { client.uploads(ch1) } }
        assertEquals(302, e.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun clientHasACallDeadline() {
        assertEquals(20_000, youtubeHttpClient().callTimeoutMillis)
    }
}
