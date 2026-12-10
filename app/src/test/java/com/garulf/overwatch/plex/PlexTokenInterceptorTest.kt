package com.garulf.overwatch.plex

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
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

    private val client by lazy { plexImageClient({ current }, { extras }) }

    @Before
    fun start() {
        server.start()
        other.start()
        current = server.url("/") to "test-server-token"
    }

    @After
    fun stop() {
        server.shutdown()
        other.shutdown()
    }

    private fun get(url: HttpUrl) = get(url, MockResponse())

    private fun get(url: HttpUrl, response: MockResponse) = run {
        (if (url.port == server.port) server else other).enqueue(response)
        client.newCall(Request.Builder().url(url).build()).execute().close()
    }

    private fun redirectToOther() =
        MockResponse().setResponseCode(302).setHeader("Location", other.url("/elsewhere").toString())

    @Test
    fun addsTokenForServerHost() {
        get(server.url("/photo/:/transcode"))
        val request = server.takeRequest()
        assertEquals("test-server-token", request.getHeader("X-Plex-Token"))
        assertEquals(false, request.path.orEmpty().contains("test-server-token"))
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

    @Test
    fun redirectToOtherHostCarriesNoToken() {
        other.enqueue(MockResponse())
        get(server.url("/photo/:/transcode"), redirectToOther())
        server.takeRequest()
        val hop = other.takeRequest()
        assertNull(hop.getHeader("X-Plex-Token"))
        assertNull(hop.getHeader("X-Plex-Client-Identifier"))
    }

    @Test
    fun apiClientDoesNotFollowRedirects() {
        server.enqueue(redirectToOther())
        val api = OkHttpClient.Builder().plexApiDefaults().build()
        val request = Request.Builder().url(server.url("/")).header("X-Plex-Token", "test-server-token").build()
        api.newCall(request).execute().use { assertEquals(302, it.code) }
        assertEquals(0, other.requestCount)
    }

    @Test
    fun steamCdnRequestsNeverGetPlexHeaders() {
        val steam = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/440/header.jpg".toHttpUrl()
        val seen = mutableListOf<Request>()
        val chain = java.lang.reflect.Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(okhttp3.Interceptor.Chain::class.java),
        ) { _, method, args ->
            when (method.name) {
                "request" -> Request.Builder().url(steam).build()
                "proceed" -> {
                    seen += args!![0] as Request
                    null
                }
                else -> error("unexpected ${method.name}")
            }
        } as okhttp3.Interceptor.Chain
        PlexTokenInterceptor({ current }, { extras }).intercept(chain)
        val forwarded = seen.single()
        assertNull(forwarded.header("X-Plex-Token"))
        assertNull(forwarded.header("X-Plex-Client-Identifier"))
        assertNull(forwarded.header("X-Plex-Product"))
    }
}
