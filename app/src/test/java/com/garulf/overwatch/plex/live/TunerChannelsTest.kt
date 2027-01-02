package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexServerClient
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val GUIDE = "tv.plex.providers.epg.xmltv:7"
private const val SESSION = "/livetv/sessions/abc-123"

@RunWith(RobolectricTestRunner::class)
class TunerChannelsTest {
    private val plex = MockWebServer()
    private val asked = CopyOnWriteArrayList<RecordedRequest>()
    private val answers = HashMap<String, MockResponse>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var reachable = true
    private var person = "someone"
    private var lookups = 0
    private var now = LIVE_NOON
    private var holdTune: CountDownLatch? = null
    private val tuneAsked = CountDownLatch(1)
    private lateinit var source: TunerChannels

    private val channel = LiveChannel(LiveOrigin.TUNER, "C7.1", "C7.1", "City News", "7.1")
    private val tunePath = "/livetv/dvrs/7/channels/C7.1/tune"

    @Before
    fun setUp() {
        plex.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                val path = request.requestUrl!!.encodedPath
                if (path == tunePath) {
                    tuneAsked.countDown()
                    holdTune?.await(10, TimeUnit.SECONDS)
                }
                return answers[path] ?: if (path == "/:/timeline") MockResponse() else MockResponse().setResponseCode(404)
            }
        }
        plex.start()
        answers["/media/providers"] = json(
            """{"MediaContainer":{"MediaProvider":[{"identifier":"com.plexapp.plugins.library"},{"identifier":"$GUIDE","protocols":"livetv"}]}}""",
        )
        answers[tunePath] = json(
            """{"MediaContainer":{"MediaSubscription":[{"key":"1","MediaGrabOperation":[{"Metadata":{"key":"$SESSION","ratingKey":"55"}}]}]}}""",
        )
        val server = PlexServerClient(OkHttpClient(), plex.url("/").toString(), "viewer-token", { PlexHeaders("tv-1", "1.0", "14", "Test TV") })
        source = TunerChannels(LiveReleases(scope), { person }, { now }) {
            lookups++
            if (reachable) server.liveTv() else null
        }
    }

    @After
    fun tearDown() {
        holdTune?.countDown()
        scope.cancel()
        plex.shutdown()
    }

    private fun json(body: String) = MockResponse().setBody(body)

    private fun paths() = asked.map { it.requestUrl!!.encodedPath }

    private fun states() = asked.filter { it.requestUrl!!.encodedPath == "/:/timeline" }.map { it.requestUrl!!.queryParameter("state") }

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
    fun channelsLoseTheNumberFromTheirName() = runBlocking {
        answers["/$GUIDE/lineups/dvr/channels"] = json(
            """{"MediaContainer":{"Channel":[
            {"id":"C7.1","gridKey":"C7.1","vcn":"7.1","title":"7.1 City News","thumb":"http://tuner.test/7.png"},
            {"id":"C9","vcn":"9","callSign":"9 KTST"},{"id":"bad/key","title":"Odd"},{"vcn":"3"},{"id":"C5","title":"Locked","drm":true}]}}""",
        )
        val found = source.channels()
        assertEquals(listOf("City News", "KTST"), found.map { it.title })
        assertEquals(PlexArt("http://tuner.test/7.png", PlexArtSizes.LOGO), found[0].logo)
        assertEquals("7.1", found[0].number)
    }

    @Test
    fun programmesAreAskedForTheWholeWindowAndFindTheirChannel() = runBlocking {
        val noon = LIVE_NOON / 1000
        answers["/$GUIDE/grid"] = json(
            """{"MediaContainer":{"Metadata":[
            {"type":"episode","title":"Harbor - S01E02 - Fog","grandparentTitle":"Harbor","Media":[{"channelIdentifier":"C7.1","beginsAt":$noon,"endsAt":${noon + 3600}}]},
            {"type":"movie","title":"Late Film","Media":[{"channelVcn":"7.1","beginsAt":${noon + 3600},"endsAt":${noon + 7200}}]},
            {"type":"movie","title":"Elsewhere","Media":[{"channelIdentifier":"C8","beginsAt":$noon,"endsAt":${noon + 3600}}]}]}}""",
        )
        val found = source.programmes(listOf(channel), LIVE_NOON, LIVE_NOON + 24 * LIVE_HOUR)
        assertEquals(setOf(channel.id), found.keys)
        assertEquals(listOf("S01E02 - Fog", "Late Film"), found.getValue(channel.id).map { it.title })
        val query = asked.last().requestUrl!!
        assertEquals("${noon + 24 * 3600}", query.queryParameter("beginsAt<"))
        assertEquals("$noon", query.queryParameter("endsAt>"))
    }

    @Test
    fun aProgrammeKeepsWhatTheGuideSaysAboutIt() = runBlocking {
        val noon = LIVE_NOON / 1000
        answers["/$GUIDE/grid"] = json(
            """{"MediaContainer":{"Metadata":[
            {"type":"movie","title":"Late Film","year":2021,"contentRating":"PG-13","originallyAvailableAt":"2021-03-14 00:00:00",
            "Genre":[{"tag":"Drama"}],"Role":[{"id":4,"tag":"Ada Vale","role":"Keeper","thumb":"/ada"},{"role":"Nobody"}],
            "Rating":[{"image":"imdb://image.rating","type":"audience","value":8.1},{"image":"other://x","value":3}],
            "Media":[{"channelVcn":"7.1","beginsAt":$noon,"endsAt":${noon + 3600}}]}]}}""",
        )
        val found = source.programmes(listOf(channel), LIVE_NOON, LIVE_NOON + LIVE_HOUR).getValue(channel.id).single()
        assertEquals(PlexKind.MOVIE to 2021, found.kind to found.year)
        val expected = PlexRichDetail(
            contentRating = "PG-13", releaseDate = "2021-03-14", genres = listOf("Drama"),
            cast = listOf(PlexPerson("4", "Ada Vale", "Keeper", "/ada")), ratings = listOf(PlexRating(RatingSource.IMDB, false, 8.1)),
        )
        assertEquals(expected, found.rich)
    }

    @Test
    fun aServerWithoutATunerHasNoChannelsAndNoProblem() = runBlocking {
        answers["/media/providers"] = json("""{"MediaContainer":{"MediaProvider":[{"identifier":"com.plexapp.plugins.library"}]}}""")
        assertEquals(emptyList<LiveChannel>(), source.channels())
        assertEquals(emptyList<LiveCategory>(), source.categories())
        assertEquals(TUNER_MISSING, source.status())
    }

    @Test
    fun aPersonWithoutTunerAccessIsToldInSettings() = runBlocking {
        answers["/media/providers"] = MockResponse().setResponseCode(403)
        assertEquals(emptyList<LiveChannel>(), source.channels())
        assertEquals(TUNER_REFUSED, source.status())
    }

    @Test
    fun anUnreachableServerSaysSo() = runBlocking {
        reachable = false
        assertEquals(TUNER_UNREACHABLE, reasonOf { source.channels() })
        assertEquals(TUNER_UNREACHABLE, source.status())
    }

    @Test
    fun aServerThatIsOffIsNotAskedAgainRightAway() = runBlocking {
        reachable = false
        repeat(2) { assertEquals(TUNER_UNREACHABLE, reasonOf { source.channels() }) }
        assertEquals(1, lookups)
        reachable = true
        now += TUNER_RETRY_MS
        assertEquals(1, source.categories().size)
    }

    @Test
    fun anotherPlexUserLooksForTheTunerAgain() = runBlocking {
        source.tune(channel)
        source.tune(channel)
        assertEquals(1, lookups)
        person = "someone else"
        source.tune(channel)
        assertEquals(2, lookups)
    }

    @Test
    fun aTunedChannelPlaysFromTheServerAndIsGivenBack() = runBlocking {
        val stream = source.tune(channel)
        assertEquals("POST", asked.last { it.requestUrl!!.encodedPath == tunePath }.method)
        assertEquals(plex.url("$SESSION/tv-1/index.m3u8?offset=-1.000000").toString(), stream.url)
        answers["$SESSION/tv-1/index.m3u8"] = json("#EXTM3U")
        stream.http.newCall(Request.Builder().url(stream.url).build()).execute().use { assertEquals(200, it.code) }
        assertEquals("viewer-token", asked.last().getHeader("X-Plex-Token"))
        stream.report(LiveState.PLAYING)
        stream.release()
        assertEquals(listOf("playing", "stopped"), states())
        val stop = asked.last().requestUrl!!
        assertEquals("0", stop.queryParameter("continuing"))
        assertEquals(SESSION, stop.queryParameter("key"))
        assertEquals("55", stop.queryParameter("ratingKey"))
        assertEquals(1, asked.mapNotNull { it.getHeader("X-Plex-Session-Identifier") }.toSet().size)
    }

    @Test
    fun aConvertedChannelAlsoStopsItsConversion() = runBlocking {
        val stream = source.tune(channel)
        val url = stream.convert!!()
        assertTrue(url, "path=%2Flivetv%2Fsessions%2Fabc-123" in url)
        stream.release()
        assertEquals("/video/:/transcode/universal/stop", paths().last())
        assertEquals(listOf("stopped"), states())
    }

    @Test
    fun busyAndRefusedTunersSayWhy() = runBlocking {
        for ((code, reason) in listOf(409 to TUNER_BUSY, 503 to TUNER_BUSY, 403 to TUNER_REFUSED, 500 to TUNER_FAILED)) {
            answers[tunePath] = MockResponse().setResponseCode(code)
            assertEquals(reason, reasonOf { source.tune(channel) })
        }
        answers[tunePath] = json("""{"MediaContainer":{}}""")
        assertEquals(TUNER_FAILED, reasonOf { source.tune(channel) })
    }

    @Test
    fun leavingWhileItTunesStillGivesTheTunerBackBeforeTheNextOne() = runBlocking {
        val hold = CountDownLatch(1)
        holdTune = hold
        val leaving = launch(Dispatchers.Default) { source.tune(channel) }
        assertTrue(tuneAsked.await(10, TimeUnit.SECONDS))
        leaving.cancelAndJoin()
        hold.countDown()
        assertNotNull(source.tune(channel))
        assertEquals(listOf(tunePath, "/:/timeline", tunePath), paths().filter { it == tunePath || it == "/:/timeline" })
        assertEquals(listOf("stopped"), states())
    }
}
