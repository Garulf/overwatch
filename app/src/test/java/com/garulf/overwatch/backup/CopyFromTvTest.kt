package com.garulf.overwatch.backup

import com.garulf.overwatch.backup.share.FoundTv
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CopyFromTvTest {
    private lateinit var server: MockWebServer

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun tv(host: String = server.hostName, port: Int = server.port) =
        FoundTv("Overwatch Test TV", "Test TV", host, port, "0123456789abcdef")

    private fun copier(maxBytes: Long = 1_048_576) = CopyFromTv({ copyFromTvClient() }, maxBytes)

    @Test
    fun sendsCodeAndReturnsBody() = runBlocking {
        server.enqueue(MockResponse().setBody("{\"schema\":5}"))
        assertEquals(CopyResult.Ok("{\"schema\":5}"), copier().download(tv(), "123456"))
        val request = server.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("/backup?code=123456", request?.path)
    }

    @Test
    fun forbiddenIsWrongCode() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Wrong code."))
        assertEquals(CopyResult.WrongCode, copier().download(tv(), "000000"))
    }

    @Test
    fun lockedIsLocked() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(423))
        assertEquals(CopyResult.Locked, copier().download(tv(), "000000"))
    }

    @Test
    fun oversizeRefused() = runBlocking {
        server.enqueue(MockResponse().setBody("x".repeat(200)))
        assertEquals(CopyResult.TooLarge, copier(maxBytes = 100).download(tv(), "123456"))
    }

    @Test
    fun deadHostUnreachable() = runBlocking {
        val port = server.port
        server.shutdown()
        assertEquals(CopyResult.Unreachable, copier().download(tv(port = port), "123456"))
    }

    @Test
    fun scopedIpv6HostUnreachable() = runBlocking {
        assertEquals(CopyResult.Unreachable, copier().download(tv(host = "fe80::1%wlan0"), "123456"))
    }

    @Test
    fun redirectNotFollowed() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/elsewhere"))
        server.enqueue(MockResponse().setBody("second"))
        assertEquals(CopyResult.Unreachable, copier().download(tv(), "123456"))
        assertEquals(1, server.requestCount)
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertNull(server.takeRequest(200, TimeUnit.MILLISECONDS))
    }
}
