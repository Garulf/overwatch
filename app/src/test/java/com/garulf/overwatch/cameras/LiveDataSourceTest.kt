package com.garulf.overwatch.cameras

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveDataSourceTest {
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val closed = CountDownLatch(1)
    private var reply: (WebSocket) -> Unit = {}

    @After
    fun tearDown() = server.shutdown()

    private fun source(silenceMs: Long = 5_000): LiveDataSource {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                asked += text
                reply(webSocket)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) = closed.countDown()
        }))
        return LiveDataSource(OkHttpClient(), Request.Builder().url(server.url("/live")).build(), "avc1", silenceMs)
    }

    private fun LiveDataSource.begin() = open(DataSpec.Builder().setUri(server.url("/live").toString()).build())

    private fun LiveDataSource.take(count: Int): ByteArray {
        val bytes = ByteArray(count)
        var at = 0
        while (at < count) at += read(bytes, at, minOf(3, count - at))
        return bytes
    }

    @Test
    fun asksForTheCodecsAndReadsTheBytesInOrder() {
        reply = { socket ->
            socket.send("""{"type":"mse","value":"video/mp4"}""")
            socket.send(byteArrayOf(1, 2, 3, 4, 5).toByteString())
            socket.send(byteArrayOf().toByteString())
            socket.send(byteArrayOf(6, 7).toByteString())
        }
        val source = source()
        assertEquals(C.LENGTH_UNSET.toLong(), source.begin())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7), source.take(7))
        assertEquals(listOf("""{"type":"mse","value":"avc1"}"""), asked)
        source.close()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertThrows(IOException::class.java) { source.read(ByteArray(1), 0, 1) }
    }

    @Test
    fun anErrorFromFrigateEndsTheStream() {
        reply = { it.send("""{"type":"error","value":"mse: codecs not matched"}""") }
        val source = source()
        source.begin()
        val error = assertThrows(IOException::class.java) { source.take(1) }
        assertTrue("codecs not matched" in error.message.orEmpty())
        source.close()
    }

    @Test
    fun aSilentStreamEnds() {
        val source = source(silenceMs = 200)
        source.begin()
        assertThrows(IOException::class.java) { source.take(1) }
        source.close()
    }

    @Test
    fun aRefusedConnectionEndsTheStream() {
        server.enqueue(MockResponse().setResponseCode(403))
        val source = LiveDataSource(OkHttpClient(), Request.Builder().url(server.url("/live")).build(), "avc1")
        source.begin()
        assertThrows(IOException::class.java) { source.take(1) }
        source.close()
    }

    @Test
    fun soundIsOnlyAskedForFullScreen() {
        assertFalse("opus" in liveCodecs(h265 = true, sound = false))
        assertTrue("opus" in liveCodecs(h265 = false, sound = true))
        assertFalse("hvc1" in liveCodecs(h265 = false, sound = true))
        assertTrue("hvc1" in liveCodecs(h265 = true, sound = false))
    }
}
