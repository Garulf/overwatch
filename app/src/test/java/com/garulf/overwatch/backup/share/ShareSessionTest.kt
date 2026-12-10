package com.garulf.overwatch.backup.share

import java.net.ServerSocket
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareSessionTest {
    private fun session(port: Int) = ShareSession("123456", "127.0.0.1", { "" }, { "f.json" }, port)

    @Test
    fun startReportsTrueAndPublishesTheUrl() {
        val session = session(port = 0)
        assertTrue(session.start())
        assertTrue(session.url!!.startsWith("http://127.0.0.1:"))
        session.stop()
        assertEquals(ShareStatus.STOPPED, session.status)
    }

    @Test
    fun startReportsFalseWhenThePortCannotBeBound() {
        ServerSocket(0).use { taken ->
            val session = session(port = taken.localPort)
            assertFalse(session.start())
            assertNull(session.url)
        }
    }

    @Test
    fun channelsUploadSetsStatus() {
        val session = session(port = 0)
        assertTrue(session.start())
        try {
            val request = okhttp3.Request.Builder().url(session.url!! + "channels")
                .header("X-Overwatch-Code", "123456")
                .post("UC0000000000000000000001".toRequestBody("text/plain".toMediaType()))
                .build()
            okhttp3.OkHttpClient().newCall(request).execute().use { assertEquals(202, it.code) }
            assertEquals("UC0000000000000000000001", session.uploadedChannels)
            assertEquals(ShareStatus.CHANNELS_RECEIVED, session.status)
            assertNull(session.uploadedText)
            session.clearChannels()
            assertNull(session.uploadedChannels)
        } finally {
            session.stop()
        }
    }
}
