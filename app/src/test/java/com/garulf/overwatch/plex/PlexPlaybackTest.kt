package com.garulf.overwatch.plex

import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexPlaybackTest {
    private val server = MockWebServer().apply { start() }
    private val token = "selected-viewer"
    private val client = PlexServerClient(
        OkHttpClient(),
        server.url("/").toString(),
        token,
        { PlexHeaders("test-player", "1", "14", "Test TV") },
    )

    @After
    fun tearDown() = server.shutdown()

    private fun request(path: String): RecordedRequest = server.takeRequest().also {
        assertEquals(path, it.requestUrl!!.encodedPath)
        assertEquals(token, it.getHeader("X-Plex-Token"))
        assertEquals("test-player", it.getHeader("X-Plex-Client-Identifier"))
        assertFalse(it.requestLine.contains(token))
        assertFalse(it.requestLine.contains("X-Plex-Token", ignoreCase = true))
    }

    private suspend fun playback(): PlexPlayback {
        server.enqueue(MockResponse().setBody(metadata))
        val session = checkNotNull(client.playback("42"))
        val url = request("/library/metadata/42").requestUrl!!
        assertEquals("1", url.queryParameter("includeMarkers"))
        assertEquals("1", url.queryParameter("includeChapters"))
        return session
    }

    @Test
    fun preservesPlexIndexesTracksChaptersAndSkipTimes() = runTest {
        val session = playback()
        assertEquals(25000L, session.item.viewOffsetMs)
        assertEquals(listOf(1, 2), session.versions.map { it.index })
        val version = session.versions.first()
        assertEquals("1080p · HDR10 · H264", version.label)
        assertEquals(listOf(0, 1), version.parts.map { it.index })
        assertEquals(listOf(60_000L, 70_000L), version.parts.map { it.durationMs })
        val part = version.parts.first()
        assertEquals(server.url("/library/parts/1/123/file.mkv").toString(), part.url)
        assertEquals(
            listOf(
                PlexTrack(11, StreamKind.AUDIO, "English", true, "en", "aac", null, 1),
                PlexTrack(12, StreamKind.SUBTITLE, "French", false, "fra", "srt", server.url("/library/streams/12").toString()),
            ),
            part.tracks,
        )
        assertEquals(listOf(PlexMarker("intro", 10_000, 30_000)), session.markers)
        assertEquals(listOf(PlexChapter("Arrival", 0), PlexChapter("Chapter 2", 30_000)), session.chapters)
    }

    @Test
    fun mediaAndTimelineShareAViewerAndSessionWithNoTokenInUrls() = runTest {
        val session = playback()
        val part = session.versions.first().parts.first()
        server.enqueue(MockResponse().setResponseCode(206))
        val get = Request.Builder().url(part.url).header("Range", "bytes=100-").build()
        session.http.newCall(get).execute().close()
        val media = request("/library/parts/1/123/file.mkv")
        assertEquals("bytes=100-", media.getHeader("Range"))
        val sessionId = checkNotNull(media.getHeader(SESSION_HEADER))
        server.enqueue(MockResponse())
        session.timeline("paused", 55_000, 130_000)
        val progress = request("/:/timeline")
        assertEquals("POST", progress.method)
        assertEquals(sessionId, progress.getHeader(SESSION_HEADER))
        val url = progress.requestUrl!!
        assertEquals("42", url.queryParameter("ratingKey"))
        assertEquals("/library/metadata/42", url.queryParameter("key"))
        assertEquals("55000", url.queryParameter("time"))
        assertEquals("130000", url.queryParameter("duration"))
        assertEquals("paused", url.queryParameter("state"))
    }

    @Test
    fun changingQualityGetsAnIndependentTranscoderSessionAndStopsOnlyTheOldOne() = runTest {
        val session = playback()
        val version = session.versions.first()
        val part = version.parts.last()
        val first = session.transcode(version, part, 4000, "1280x720", 21, 22)
        val second = session.transcode(version, part, subtitleStreamId = 0)
        server.enqueue(MockResponse())
        session.http.newCall(Request.Builder().url(first.url).build()).execute().close()
        val start = request("/video/:/transcode/universal/start.m3u8")
        val url = start.requestUrl!!
        assertEquals("/library/metadata/42", url.queryParameter("path"))
        assertEquals("1", url.queryParameter("mediaIndex"))
        assertEquals("1", url.queryParameter("partIndex"))
        assertEquals("hls", url.queryParameter("protocol"))
        assertEquals("0", url.queryParameter("directPlay"))
        assertEquals("4000", url.queryParameter("videoBitrate"))
        assertEquals("1280x720", url.queryParameter("videoResolution"))
        assertEquals("21", url.queryParameter("audioStreamID"))
        assertEquals("22", url.queryParameter("subtitleStreamID"))
        assertEquals("burn", url.queryParameter("subtitles"))
        assertTrue(start.getHeader("X-Plex-Client-Profile-Extra")!!.contains("videoCodec=h264"))
        val id = checkNotNull(url.queryParameter("session"))
        assertNotEquals(id, second.url.toHttpUrl().queryParameter("session"))
        assertEquals("none", second.url.toHttpUrl().queryParameter("subtitles"))
        val segment = "/video/:/transcode/universal/session/$id/base/0.ts"
        server.enqueue(MockResponse())
        session.http.newCall(Request.Builder().url(server.url(segment)).build()).execute().close()
        assertEquals(start.getHeader(SESSION_HEADER), request(segment).getHeader(SESSION_HEADER))
        server.enqueue(MockResponse().setResponseCode(404))
        first.stop()
        val stop = request("/video/:/transcode/universal/stop")
        assertEquals(id, stop.requestUrl!!.queryParameter("session"))
        assertEquals(start.getHeader(SESSION_HEADER), stop.getHeader(SESSION_HEADER))
    }

    @Test
    fun rejectsUntrustedMediaPathsRedirectsAndPlaylistTargets() = runTest {
        val session = playback()
        val external = MockWebServer().apply { start() }
        try {
            val target = external.url("/video/:/transcode/universal/session/other/base/0.ts")
            external.enqueue(MockResponse())
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target.toString()))
            val url = session.versions.first().parts.first().url
            session.http.newCall(Request.Builder().url(url).build()).execute().use { assertEquals(302, it.code) }
            assertThrows(IOException::class.java) {
                session.http.newCall(Request.Builder().url(target).build()).execute().close()
            }
            assertThrows(IOException::class.java) {
                val unrelated = Request.Builder().url(server.url("/:/unscrobble")).build()
                session.http.newCall(unrelated).execute().close()
            }
            assertEquals(0, external.requestCount)
        } finally {
            external.shutdown()
        }
        assertNull(client.playback("../other"))
        server.enqueue(MockResponse().setBody(metadata.replace("/library/parts/", "//other/")))
        assertNull(client.playback("42"))
    }

    private val metadata = """
        {"MediaContainer":{"Metadata":[{"ratingKey":"42","type":"episode","viewOffset":25000,
          "Marker":[{"type":"intro","startTimeOffset":10000,"endTimeOffset":30000},
                    {"type":"credits","startTimeOffset":40000,"endTimeOffset":20000}],
          "Chapter":[{"tag":"Arrival","startTimeOffset":0},{"startTimeOffset":30000}],
          "Media":[
            {"Part":[{"id":3,"key":"/library/parts/3/file.mp4"},{"id":4,"key":"//other/file.mp4"}]},
            {"videoResolution":"1080","videoCodec":"h264","Part":[
              {"id":1,"key":"/library/parts/1/123/file.mkv","duration":60000,"Stream":[
                {"id":10,"index":0,"streamType":1,"colorTrc":"smpte2084"},
                {"id":11,"index":1,"streamType":2,"displayTitle":"English","selected":true,"languageTag":"en","codec":"aac"},
                {"id":12,"streamType":3,"title":"French","languageCode":"fra","key":"/library/streams/12","codec":"srt"},
                {"id":13,"streamType":3,"key":"/library/streams/13?X-Plex-Token=bad"},
                {"id":14,"streamType":3,"key":"/library/streams/../../other"}]},
              {"id":2,"key":"/library/parts/2/123/file.mkv","duration":70000}]},
            {"Part":[{"id":5,"key":"/library/parts/5/123/file.mp4"}]}
          ]}]}}
    """.trimIndent()
}
