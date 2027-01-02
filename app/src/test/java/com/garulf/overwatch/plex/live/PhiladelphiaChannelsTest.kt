package com.garulf.overwatch.plex.live

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PhiladelphiaChannelsTest {
    private val youtube = MockWebServer()
    private val local = PhiladelphiaChannels(youtube.url("/player"))
    private var free = true
    private val guide = LiveGuide(listOf(local), enabled = { liveOrigins(free, tuner = true) })

    @After
    fun close() = youtube.shutdown()

    @Test
    fun philadelphiaIsPartOfFreeChannelsAndHasNoBroadcastListings() = runTest {
        val category = guide.categories().value.single()
        assertEquals("Philadelphia", category.title)
        val stations = guide.channels(category).value
        assertEquals(guide.channels().value, stations)
        assertEquals(
            listOf("LOCAL:kyw-news", "LOCAL:wpvi-news", "LOCAL:wpvi-weather", "LOCAL:wcau-news", "LOCAL:wtxf-news"),
            stations.map { it.id },
        )
        assertTrue(stations.all { !it.origin.usesTuner && it.number == null })
        assertEquals(stations.associate { it.id to emptyList<Programme>() }, guide.programmes(stations, 0, 1000).value)
        assertTrue(guide.channels(LiveCategory("philadelphia", "Plex")).value.isEmpty())
        free = false
        assertTrue(guide.categories().value.isEmpty())
        assertTrue(guide.channels().value.isEmpty())
        assertEquals(setOf(LiveOrigin.TUNER), liveOrigins(free, tuner = true))
        assertEquals(0, youtube.requestCount)
    }

    @Test
    fun actionNewsGetsAFreshManifestWithoutChangingItsFavoriteId() = runTest {
        val favorite = "LOCAL:wpvi-news"
        for (session in 1..2) {
            val url = "https://manifest.googlevideo.com/live/$session.m3u8?session=$session"
            youtube.enqueue(MockResponse().setBody("""{"streamingData":{"hlsManifestUrl":"$url"}}"""))
            val channel = guide.channels().value.single { it.id == favorite }
            assertEquals(url, guide.tune(channel).url)
            val request = youtube.takeRequest()
            assertEquals("POST", request.method)
            assertTrue(request.body.readUtf8().contains("\"videoId\":\"sNi1KbGCJ3o\""))
            assertNull(request.getHeader("X-Plex-Token"))
            assertNull(request.getHeader("Authorization"))
        }
    }

    @Test
    fun aFailedVideoLookupLeavesDirectStationsPlayable() = runTest {
        val stations = guide.channels().value
        val news = stations.single { it.key == "wpvi-news" }
        youtube.enqueue(MockResponse().setResponseCode(503))
        youtube.enqueue(MockResponse().setBody("unreadable"))
        youtube.enqueue(MockResponse().setBody("{}"))
        youtube.enqueue(MockResponse().setBody("""{"streamingData":{"hlsManifestUrl":"https://notgooglevideo.com/live.m3u8"}}"""))
        repeat(4) {
            try {
                guide.tune(news)
                fail("Expected an unavailable stream")
            } catch (failure: LiveFailure) {
                assertTrue(failure.reason.contains("6abc"))
            }
        }
        for (channel in stations - news) {
            val stream = guide.tune(channel)
            assertEquals(channel.stream, stream.url)
            assertTrue(stream.url.startsWith("https://") && ".m3u8" in stream.url)
            assertFalse(stream.url.contains("X-Plex-Token"))
            assertTrue(stream.http.networkInterceptors.isEmpty())
        }
        assertEquals(4, youtube.requestCount)
    }
}
