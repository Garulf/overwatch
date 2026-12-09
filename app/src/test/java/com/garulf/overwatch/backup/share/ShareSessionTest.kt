package com.garulf.overwatch.backup.share

import java.net.ServerSocket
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
}
