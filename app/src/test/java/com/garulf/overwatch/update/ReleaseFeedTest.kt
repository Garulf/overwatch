package com.garulf.overwatch.update

import java.io.File
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReleaseFeedTest {
    @get:Rule val temp = TemporaryFolder()

    private val server = MockWebServer()
    private val routes = mutableMapOf<String, MockResponse>()
    private lateinit var feed: ReleaseFeed

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                routes[request.path] ?: MockResponse().setResponseCode(404)
        }
        server.start()
        feed = ReleaseFeed(
            http = OkHttpClient(),
            cache = FeedCache(temp.newFolder("feed")),
            api = server.url("/"),
            repo = "Garulf/overwatch",
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun resource(name: String) = javaClass.getResource("/update/$name")!!.readText()

    private fun serve(path: String, body: String, code: Int = 200) {
        routes[path] = MockResponse().setResponseCode(code).setBody(body).setHeader("ETag", "\"etag-$path\"")
    }

    private val latestPath = "/repos/Garulf/overwatch/releases/latest"
    private val previewPath = "/repos/Garulf/overwatch/releases/tags/release-preview"

    private fun found(result: FeedResult) = (result as FeedResult.Found).release

    @Test
    fun stableReadsLatest() = runTest {
        serve(latestPath, resource("latest.json"))
        val release = found(feed.latest(UpdateChannel.STABLE))
        assertEquals(ReleaseVersion("0.23.0", null), release.version)
        assertEquals("Overwatch 0.23.0", release.title)
        assertTrue(release.notes.contains("faster shelf scrolling"))
        assertEquals(Instant.parse("2026-12-14T18:02:11Z"), release.publishedAt)
        assertEquals("overwatch-0.23.0.apk", release.apk.name)
        assertEquals(31_457_280L, release.apk.size)
        assertEquals("overwatch-0.23.0.dm", release.dm.name)
        assertEquals("SHA256SUMS", release.sums.name)
        assertEquals(
            "https://github.com/Garulf/overwatch/releases/download/v0.23.0/overwatch-0.23.0.apk",
            release.apk.url.toString(),
        )
    }

    @Test
    fun stableNeverAsksForPreview() = runTest {
        serve(latestPath, resource("latest.json"))
        feed.latest(UpdateChannel.STABLE)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun betaPicksHigherOfStableAndPreview() = runTest {
        serve(latestPath, resource("latest.json"))
        serve(previewPath, resource("preview.json"))
        assertEquals(ReleaseVersion("0.24.0", 2), found(feed.latest(UpdateChannel.BETA)).version)
    }

    @Test
    fun betaFallsBackToStableWhenPreviewOlder() = runTest {
        serve(latestPath, resource("latest.json"))
        serve(previewPath, resource("preview.json").replace("0.24.0-rc.2", "0.22.0-rc.1"))
        assertEquals(ReleaseVersion("0.23.0", null), found(feed.latest(UpdateChannel.BETA)).version)
    }

    @Test
    fun betaUsesPreviewWhenStableHasNoAssets() = runTest {
        serve(latestPath, resource("latest-no-assets.json"))
        serve(previewPath, resource("preview.json"))
        assertEquals(ReleaseVersion("0.24.0", 2), found(feed.latest(UpdateChannel.BETA)).version)
    }

    @Test
    fun releaseWithoutAssetsIsNothing() = runTest {
        serve(latestPath, resource("latest-no-assets.json"))
        assertEquals(FeedResult.Nothing, feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun previewMissingIsNothing() = runTest {
        serve(latestPath, resource("latest-no-assets.json"))
        assertEquals(FeedResult.Nothing, feed.latest(UpdateChannel.BETA))
    }

    @Test
    fun repoWithoutReleasesIsNothing() = runTest {
        assertEquals(FeedResult.Nothing, feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun releaseMissingTheSumsFileIsNothing() = runTest {
        serve(latestPath, resource("latest.json").replace("\"name\": \"SHA256SUMS\"", "\"name\": \"notes.txt\""))
        assertEquals(FeedResult.Nothing, feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun releaseWhoseAssetsDisagreeOnVersionIsNothing() = runTest {
        serve(latestPath, resource("latest.json").replace("overwatch-0.23.0.dm", "overwatch-0.22.0.dm"))
        assertEquals(FeedResult.Nothing, feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun sendsEtagAndUsesCacheOn304() = runTest {
        serve(latestPath, resource("latest.json"))
        val first = feed.latest(UpdateChannel.STABLE)
        assertNull(server.takeRequest().getHeader("If-None-Match"))

        routes[latestPath] = MockResponse().setResponseCode(304)
        val second = feed.latest(UpdateChannel.STABLE)
        assertEquals("\"etag-$latestPath\"", server.takeRequest().getHeader("If-None-Match"))
        assertEquals(first, second)
    }

    @Test
    fun rateLimitedIsQuietFailure() = runTest {
        routes[latestPath] = MockResponse().setResponseCode(403).setHeader("X-RateLimit-Remaining", "0")
        assertEquals(FeedResult.Failed(UpdateError.RATE_LIMITED), feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun otherForbiddenIsNetworkFailure() = runTest {
        routes[latestPath] = MockResponse().setResponseCode(403)
        assertEquals(FeedResult.Failed(UpdateError.NETWORK), feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun serverErrorIsNetworkFailure() = runTest {
        routes[latestPath] = MockResponse().setResponseCode(500)
        assertEquals(FeedResult.Failed(UpdateError.NETWORK), feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun garbledBodyIsNetworkFailure() = runTest {
        serve(latestPath, "<html>captive portal</html>")
        assertEquals(FeedResult.Failed(UpdateError.NETWORK), feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun networkErrorIsFailure() = runTest {
        routes[latestPath] = MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
        assertEquals(FeedResult.Failed(UpdateError.NETWORK), feed.latest(UpdateChannel.STABLE))
    }

    @Test
    fun betaStillOffersStableWhenPreviewFails() = runTest {
        serve(latestPath, resource("latest.json"))
        routes[previewPath] = MockResponse().setResponseCode(500)
        assertEquals(ReleaseVersion("0.23.0", null), found(feed.latest(UpdateChannel.BETA)).version)
    }

    @Test
    fun sendsUserAgentAndGitHubAcceptHeader() = runTest {
        serve(latestPath, resource("latest.json"))
        feed.latest(UpdateChannel.STABLE)
        val request = server.takeRequest()
        assertEquals("Overwatch-updater", request.getHeader("User-Agent"))
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
    }
}

class FeedCacheTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun roundTripsEtagAndMultilineBody() {
        val cache = FeedCache(File(temp.root, "nested/feed"))
        cache.put("latest", "\"abc\"", "{\n  \"a\": 1\n}\n")
        assertEquals(Cached("\"abc\"", "{\n  \"a\": 1\n}\n"), cache.get("latest"))
    }

    @Test
    fun missingKeyIsNull() {
        assertNull(FeedCache(temp.root).get("preview"))
    }

    @Test
    fun keysDoNotShareEntries() {
        val cache = FeedCache(temp.root)
        cache.put("latest", "a", "one")
        cache.put("preview", "b", "two")
        assertEquals("one", cache.get("latest")!!.body)
        assertEquals("two", cache.get("preview")!!.body)
    }
}
