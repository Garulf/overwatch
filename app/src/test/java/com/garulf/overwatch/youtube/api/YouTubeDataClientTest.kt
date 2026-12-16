package com.garulf.overwatch.youtube.api

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.oauth.assertThrowsSuspend
import com.garulf.overwatch.youtube.youtubeHttpClient
import java.io.IOException
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class YouTubeDataClientTest {
    private val server = MockWebServer()
    private lateinit var client: YouTubeDataClient

    @Before
    fun setUp() {
        server.start()
        client = YouTubeDataClient(http = { youtubeHttpClient() }, base = server.url("/youtube/v3/"))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun id(n: Int) = "UC" + n.toString().padStart(22, '0')

    private fun page(from: Int, count: Int, next: String?): String {
        val items = (from until from + count).joinToString(",") { n ->
            """{"snippet":{"title":"Channel $n","resourceId":{"kind":"youtube#channel","channelId":"${id(n)}"}}}"""
        }
        val token = next?.let { ""","nextPageToken":"$it"""" }.orEmpty()
        return """{"items":[$items]$token}"""
    }

    private fun enqueue(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun video(
        videoId: String,
        title: String = "Title",
        channel: String = "Channel",
        channelId: String = id(1),
        duration: String = "PT2M3S",
    ) = """{"id":"$videoId","snippet":{"title":"$title","channelId":"$channelId","channelTitle":"$channel"},
        "contentDetails":{"duration":"$duration"}}"""

    @Test
    fun lookupBatchesOnlyDistinctSearchIdsAndUsesAuthoritativeDetails() = runTest {
        val first = "aB3-de_1234"
        val second = "01234567890"
        enqueue(
            """{"items":[
            {"id":{"videoId":"$first"},"snippet":{"title":"Search &amp; result"}},
            {"id":{"videoId":"$first"}},
            {"id":{"videoId":" $second"}},
            {"id":{"videoId":"$second"}}
            ]}""",
        )
        enqueue(
            """{"items":[
            ${video("v0000000009")},
            ${video(first, title = "  Title & more ", channel = " Channel ")},
            ${video(first)},
            ${video(second, duration = "P1DT2H3M4S")}
            ]}""",
        )

        val videos = client.lookupVideos("test-access", " Title & more ", " Channel ")
        assertEquals(
            listOf(
                YouTubeVideo(first, ChannelId(id(1)), "Channel", "Title & more", 0L, 123_000L),
                YouTubeVideo(second, ChannelId(id(1)), "Channel", "Title", 0L, 93_784_000L),
            ),
            videos,
        )
        assertEquals(2, server.requestCount)
        val search = server.takeRequest()
        val details = server.takeRequest()
        assertEquals("Bearer test-access", search.getHeader("Authorization"))
        assertEquals("Bearer test-access", details.getHeader("Authorization"))
        with(search.requestUrl!!) {
            assertEquals("/youtube/v3/search", encodedPath)
            assertEquals("snippet", queryParameter("part"))
            assertEquals("video", queryParameter("type"))
            assertEquals("Title & more Channel", queryParameter("q"))
            assertEquals("5", queryParameter("maxResults"))
        }
        with(details.requestUrl!!) {
            assertEquals("/youtube/v3/videos", encodedPath)
            assertEquals("snippet,contentDetails", queryParameter("part"))
            assertEquals("$first,$second", queryParameter("id"))
            assertNull(queryParameter("q"))
        }
    }

    @Test
    fun lookupAvoidsIncompleteQueriesAndSkipsDetailsWithoutExactVideoIds() = runTest {
        enqueue(
            """{"items":[null,{"id":"v0000000001"},{"id":{"channelId":"${id(1)}"}},
                {"id":{"videoId":"v000000000!"}},{"id":{"videoId":" v0000000001"}},
                {"id":{"videoId":12345678901}}]}""",
        )
        assertTrue(client.lookupVideos("t", " ", "Channel").isEmpty())
        assertTrue(client.lookupVideos("t", "Title", " ").isEmpty())
        assertEquals(0, server.requestCount)
        assertTrue(client.lookupVideos("t", "Title", "Channel").isEmpty())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun lookupSkipsMalformedDetailsAndLiveVideosWithoutLosingValidItems() = runTest {
        val bad = "v0000000001"
        val good = "v0000000002"
        enqueue("""{"items":[{"id":{"videoId":"$bad"}},{"id":{"videoId":"$good"}}]}""")
        enqueue(
            """{"items":[
                null,{"id":"$bad","snippet":false},
                ${video(bad, title = " ")},${video(bad, channel = "")},${video(bad, channelId = "broken")},
                ${video(bad, duration = "P0D")},${video(bad, duration = "-PT1S")},${video(bad, duration = "PT-1M70S")},
                ${video(bad, duration = "123")},${video(bad, duration = "PT9223372036854775807S")},
                ${video(good)}
            ]}""",
        )
        val videos = client.lookupVideos("t", "Title", "Channel")
        assertEquals(listOf(good), videos.map { it.videoId })
    }

    @Test
    fun lookupPropagatesAuthenticationFailuresFromDetails() = runTest {
        enqueue("""{"items":[{"id":{"videoId":"v0000000001"}}]}""")
        enqueue("{}", 401)
        assertThrowsSuspend<YouTubeUnauthorizedException> { client.lookupVideos("t", "Title", "Channel") }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun cancellingBeforeTheDetailsCallPreventsSendingIds() = runTest {
        enqueue("""{"items":[{"id":{"videoId":"v0000000001"}}]}""")
        enqueue("""{"items":[]}""")
        val http = youtubeHttpClient()
        val lookup = launch {
            val job = coroutineContext.job
            val cancellable = YouTubeDataClient(
                http = {
                    if (server.requestCount == 1) job.cancel()
                    http
                },
                base = server.url("/youtube/v3/"),
            )
            cancellable.lookupVideos("t", "Title", "Channel")
        }
        lookup.join()
        assertTrue(lookup.isCancelled)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun subscriptionsRequestMineWithBearerToken() = runTest {
        enqueue(page(1, 2, null))
        val seeds = client.subscriptions("test-access")
        val request = server.takeRequest()
        assertEquals("/youtube/v3/subscriptions", request.requestUrl!!.encodedPath)
        assertEquals("snippet", request.requestUrl!!.queryParameter("part"))
        assertEquals("true", request.requestUrl!!.queryParameter("mine"))
        assertEquals("50", request.requestUrl!!.queryParameter("maxResults"))
        assertNull(request.requestUrl!!.queryParameter("pageToken"))
        assertEquals("Bearer test-access", request.getHeader("Authorization"))
        assertEquals(listOf(ChannelSeed(ChannelId(id(1)), "Channel 1"), ChannelSeed(ChannelId(id(2)), "Channel 2")), seeds)
    }

    @Test
    fun subscriptionsFollowPages() = runTest {
        enqueue(page(1, 50, "page-2"))
        enqueue(page(51, 50, "page-3"))
        enqueue(page(101, 7, null))
        val seeds = client.subscriptions("test-access")
        assertEquals(107, seeds.size)
        server.takeRequest()
        assertEquals("page-2", server.takeRequest().requestUrl!!.queryParameter("pageToken"))
        assertEquals("page-3", server.takeRequest().requestUrl!!.queryParameter("pageToken"))
    }

    @Test
    fun subscriptionsStopAtTheCap() = runTest {
        repeat(6) { n -> enqueue(page(n * 50 + 1, 50, "page-${n + 2}")) }
        val seeds = client.subscriptions("test-access")
        assertEquals(200, seeds.size)
        assertEquals(id(200), seeds.last().id.value)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun subscriptionsHonourASmallerLimit() = runTest {
        enqueue(page(1, 50, "page-2"))
        assertEquals(30, client.subscriptions("test-access", limit = 30).size)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun repeatedPageTokenIsAFailureNotAShortList() = runTest {
        enqueue(page(1, 50, "same"))
        enqueue(page(51, 50, "same"))
        assertThrowsSuspend<IOException> { client.subscriptions("test-access") }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun badAndDuplicateChannelIdsAreSkipped() = runTest {
        enqueue(
            """{"items":[
            {"snippet":{"title":"A","resourceId":{"channelId":"${id(1)}"}}},
            {"snippet":{"title":"A again","resourceId":{"channelId":"${id(1)}"}}},
            {"snippet":{"title":"Bad","resourceId":{"channelId":"not-a-channel"}}},
            {"snippet":{"title":"Missing"}},
            {"snippet":{"title":"","resourceId":{"channelId":"${id(2)}"}}}
            ]}""",
        )
        assertEquals(listOf(ChannelSeed(ChannelId(id(1)), "A"), ChannelSeed(ChannelId(id(2)), null)), client.subscriptions("t"))
    }

    @Test
    fun unauthorizedIsItsOwnFailure() = runTest {
        enqueue("""{"error":{"code":401}}""", 401)
        assertThrowsSuspend<YouTubeUnauthorizedException> { client.subscriptions("test-access") }
    }

    @Test
    fun quotaOrServerErrorIsIo() = runTest {
        enqueue("""{"error":{"code":403,"errors":[{"reason":"quotaExceeded"}]}}""", 403)
        assertThrowsSuspend<IOException> { client.subscriptions("test-access") }
    }

    @Test
    fun unreadableBodyIsIo() = runTest {
        enqueue("<html>")
        assertThrowsSuspend<IOException> { client.subscriptions("test-access") }
    }

    @Test
    fun myChannelTitle() = runTest {
        enqueue("""{"items":[{"snippet":{"title":"Test Channel"}}]}""")
        assertEquals("Test Channel", client.myChannelTitle("test-access"))
        val request = server.takeRequest()
        assertEquals("/youtube/v3/channels", request.requestUrl!!.encodedPath)
        assertEquals("true", request.requestUrl!!.queryParameter("mine"))
    }

    @Test
    fun accountWithoutAChannelHasNoTitle() = runTest {
        enqueue("""{"items":[]}""")
        assertNull(client.myChannelTitle("test-access"))
    }
}
