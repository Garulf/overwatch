package com.garulf.overwatch.backup

import com.garulf.overwatch.backup.share.FoundTv
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertTrue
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

    private fun threadName() = Thread.currentThread().name.substringBefore(" @")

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

    @Test
    fun declaredLengthOverCapRefusedBeforeReading() = runBlocking {
        server.enqueue(
            MockResponse().setBody("x".repeat(10)).setHeader("Content-Length", "1000")
                .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END),
        )
        assertEquals(CopyResult.TooLarge, copier(maxBytes = 100).download(tv(), "123456"))
    }

    @Test
    fun wholeCallRunsAndClosesOnTheIoDispatcher() {
        val ioThreads = Executors.newSingleThreadExecutor { Thread(it, "test-io") }
        val mainThread = Executors.newSingleThreadExecutor { Thread(it, "test-main") }
        val seen = CopyOnWriteArrayList<String>()
        val client = copyFromTvClient().newBuilder()
            .addInterceptor { chain -> seen += "intercept:" + threadName(); chain.proceed(chain.request()) }
            .eventListener(object : EventListener() {
                override fun callEnd(call: Call) {
                    seen += "end:" + threadName()
                }
            })
            .build()
        try {
            server.enqueue(MockResponse().setResponseCode(403).setBody("Wrong code."))
            val copier = CopyFromTv({ client }, io = ioThreads.asCoroutineDispatcher())
            val result = runBlocking(mainThread.asCoroutineDispatcher()) { copier.download(tv(), "000000") }
            assertEquals(CopyResult.WrongCode, result)
            assertEquals(listOf("intercept:test-io", "end:test-io"), seen.toList())
        } finally {
            ioThreads.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test
    fun cancellingTheCoroutineCancelsTheCall() {
        val cancelled = CountDownLatch(1)
        val client = copyFromTvClient().newBuilder()
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    cancelled.countDown()
                }
            })
            .build()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        runBlocking {
            val job = launch(Dispatchers.Default) { CopyFromTv({ client }).download(tv(), "123456") }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            job.cancel()
            assertTrue(cancelled.await(5, TimeUnit.SECONDS))
            withTimeout(5_000) { job.join() }
        }
    }
}
