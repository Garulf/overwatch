package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexHeaders
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

private const val TOKEN = "test-account-token"
private const val NOON = 1_798_804_800_000L
private const val HOUR = 3_600_000L

class FreeChannelsTest {
    private val plex = MockWebServer()
    private val elsewhere = MockWebServer()
    private val asked = CopyOnWriteArrayList<RecordedRequest>()
    private var answer: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private var token: String? = TOKEN
    private lateinit var source: FreeChannels

    @Before
    fun setUp() {
        plex.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                return answer(request)
            }
        }
        plex.start()
        elsewhere.start()
        source = FreeChannels({ token }, { PlexHeaders("client", "1.0", "14", "Test TV") }, plex.url("/"))
    }

    @After
    fun tearDown() {
        plex.shutdown()
        elsewhere.shutdown()
        asked.forEach { assertFalse(it.requestLine, TOKEN in it.requestLine) }
    }

    private fun json(body: String) = MockResponse().setBody(body)

    private fun channel(key: String, stream: String = "/stream/$key.m3u8") = LiveChannel(LiveOrigin.FREE, key, stream, key)

    private suspend fun reasonOf(block: suspend () -> Unit): String {
        try {
            block()
        } catch (failure: LiveFailure) {
            return failure.reason
        }
        fail("No failure")
        return ""
    }

    @Test
    fun categoriesComeFromTheGuideFilters() = runTest {
        answer = {
            json(
                """{"MediaProvider":{"Feature":[{"type":"metadata","key":"/x"},{"type":"grid","key":"/grid","GridChannelFilter":[
                {"identifier":"news","title":"News"},{"identifier":"movies"},{"title":"No id"}]}]}}""",
            )
        }
        assertEquals(listOf(LiveCategory("news", "News"), LiveCategory("movies", "movies")), source.categories())
    }

    @Test
    fun protectedAndIncompleteChannelsAreLeftOut() = runTest {
        answer = {
            json(
                """{"MediaContainer":{"Channel":[
                {"gridKey":"a","title":"Alpha","thumb":"https://img/a.png","Media":[{"drm":false,"Part":[{"key":"/a.m3u8"}]}]},
                {"gridKey":"b","title":"Locked","Media":[{"drm":true,"Part":[{"key":"/b.m3u8"}]}]},
                {"gridKey":"c","title":"No stream"},
                {"title":"No key","Media":[{"Part":[{"key":"/d.m3u8"}]}]},
                {"id":"e","callSign":"Echo","Media":[{"Part":[{"key":"/e.m3u8"}]}]},
                "nonsense"]}}""",
            )
        }
        val found = source.channels(LiveCategory("news", "News"))
        assertEquals(listOf("FREE:a" to "Alpha", "FREE:e" to "Echo"), found.map { it.id to it.title })
        assertEquals("https://img/a.png", found.first().logo)
        assertEquals("news", asked.single().requestUrl!!.queryParameter("genre"))
        assertEquals(TOKEN, asked.single().getHeader("X-Plex-Token"))
    }

    @Test
    fun placeholderNumbersAreLeftOut() = runTest {
        answer = {
            json(
                """{"MediaContainer":{"Channel":[
                {"gridKey":"a","title":"Alpha","vcn":"000","key":"/a.m3u8"},
                {"gridKey":"b","title":"Bravo","vcn":"0","key":"/b.m3u8"},
                {"gridKey":"c","title":"Charlie","vcn":"100","key":"/c.m3u8"},
                {"gridKey":"d","title":"Delta","key":"/d.m3u8"}]}}""",
            )
        }
        assertEquals(listOf(null, null, "100", null), source.channels(null).map { it.number })
    }

    @Test
    fun aFewChannelsAreAskedOneByOne() = runTest {
        answer = { request ->
            when (request.requestUrl!!.queryParameter("channelGridKey")) {
                "a" -> json(
                    """{"MediaContainer":{"Metadata":[
                    {"title":"Later","Media":[{"beginsAt":${(NOON + HOUR) / 1000},"endsAt":${(NOON + 2 * HOUR) / 1000}}]},
                    {"title":"Pilot","grandparentTitle":"Show","summary":"First","Media":[{"beginsAt":$NOON,"endsAt":${NOON + HOUR}}]},
                    {"title":"Over","Media":[{"beginsAt":${(NOON - 2 * HOUR) / 1000},"endsAt":${(NOON - HOUR) / 1000}}]},
                    {"title":"No times"}]}}""",
                )
                else -> json("""{"MediaContainer":{}}""")
            }
        }
        val found = source.programmes(listOf(channel("a"), channel("b")), NOON, NOON + 3 * HOUR)
        assertEquals(emptyList<Programme>(), found["FREE:b"])
        assertEquals(
            listOf(Programme("Pilot", "Show", "First", NOON, NOON + HOUR), Programme("Later", null, null, NOON + HOUR, NOON + 2 * HOUR)),
            found.getValue("FREE:a"),
        )
    }

    /** Plex refuses a request for the guide of every channel, so there must be one for each. */
    @Test
    fun aLongListIsAlsoAskedOneByOne() = runTest {
        answer = { request ->
            when (request.requestUrl!!.queryParameter("channelGridKey")) {
                null -> MockResponse().setResponseCode(400)
                "c3" -> MockResponse().setResponseCode(404)
                "c4" -> MockResponse().setResponseCode(500)
                else -> json("""{"MediaContainer":{"Metadata":[{"title":"One","Media":[{"beginsAt":${NOON / 1000},"endsAt":${(NOON + HOUR) / 1000}}]}]}}""")
            }
        }
        val found = source.programmes(List(20) { channel("c$it") }, NOON, NOON + HOUR)
        assertEquals("One", found.getValue("FREE:c0").single().title)
        assertEquals("No schedule on Plex", emptyList<Programme>(), found["FREE:c3"])
        assertNull("Could not be loaded", found["FREE:c4"])
        assertEquals(20, asked.size)
    }

    @Test
    fun aScheduleThatCannotBeLoadedSaysWhy() = runTest {
        answer = { MockResponse().setResponseCode(500) }
        assertEquals(LIVE_UNREACHABLE, reasonOf { source.programmes(listOf(channel("a")), NOON, NOON + HOUR) })
    }

    @Test
    fun aWindowOverMidnightAsksForBothDays() = runTest {
        answer = { json("""{"MediaContainer":{}}""") }
        source.programmes(listOf(channel("a")), NOON, NOON + 13 * HOUR)
        assertEquals(2, asked.map { it.requestUrl!!.queryParameter("date") }.toSet().size)
    }

    @Test
    fun theTokenStaysWithPlexWhenTheVideoIsElsewhere() = runTest {
        answer = { MockResponse().setResponseCode(302).setHeader("Location", elsewhere.url("/live.m3u8").toString()) }
        elsewhere.enqueue(json("#EXTM3U"))
        val stream = source.tune(channel("a"))
        assertFalse(TOKEN in stream.url)
        stream.http.newCall(Request.Builder().url(stream.url).build()).execute().use { assertEquals("#EXTM3U", it.body.string()) }
        assertEquals(TOKEN, asked.single().getHeader("X-Plex-Token"))
        val outside = elsewhere.takeRequest()
        assertNull(outside.getHeader("X-Plex-Token"))
        assertNull(outside.getHeader("X-Plex-Client-Identifier"))
    }

    @Test
    fun failuresSayWhatIsWrong() = runTest {
        answer = { MockResponse().setResponseCode(401) }
        assertEquals(LIVE_REFUSED, reasonOf { source.channels() })
        answer = { MockResponse().setResponseCode(500) }
        assertEquals(LIVE_UNREACHABLE, reasonOf { source.channels() })
        answer = { json("<html>") }
        assertEquals(LIVE_UNREADABLE, reasonOf { source.channels() })
        token = null
        assertEquals(LIVE_NOT_LINKED, reasonOf { source.channels() })
        assertEquals(LIVE_NOT_LINKED, reasonOf { source.tune(channel("a")) })
    }
}
