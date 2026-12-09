package com.garulf.overwatch.plex

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlexTokenInterceptorTest {
    private val server = MockWebServer()
    private val other = MockWebServer()
    private var current: Pair<HttpUrl, String>? = null
    private val extras = mapOf("X-Plex-Client-Identifier" to "cid", "X-Plex-Product" to "Overwatch")

    private val client by lazy {
        OkHttpClient.Builder().addInterceptor(PlexTokenInterceptor({ current }, { extras })).build()
    }

    @Before
    fun start() {
        server.enqueue(MockResponse())
        other.enqueue(MockResponse())
        server.start()
        other.start()
        current = server.url("/") to "test-server-token"
    }

    @After
    fun stop() {
        server.shutdown()
        other.shutdown()
    }

    private fun get(url: HttpUrl) = client.newCall(Request.Builder().url(url).build()).execute().close()

    @Test
    fun addsTokenForServerHost() {
        get(server.url("/photo/:/transcode"))
        val request = server.takeRequest()
        assertEquals("test-server-token", request.getHeader("X-Plex-Token"))
        assertEquals("cid", request.getHeader("X-Plex-Client-Identifier"))
        assertEquals("Overwatch", request.getHeader("X-Plex-Product"))
        assertNull(request.getHeader("Accept")?.takeIf { it.contains("json") })
    }

    @Test
    fun noTokenForOtherHost() {
        get(other.url("/x"))
        val request = other.takeRequest()
        assertNull(request.getHeader("X-Plex-Token"))
        assertNull(request.getHeader("X-Plex-Client-Identifier"))
    }

    @Test
    fun noTokenWhenSignedOut() {
        current = null
        get(server.url("/x"))
        assertNull(server.takeRequest().getHeader("X-Plex-Token"))
    }
}
