package com.garulf.overwatch.status

import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class StatusReceiverTest {
    private val items = MutableStateFlow<List<Indicator>>(emptyList())
    private var rings = 0
    private val receiver = StatusReceiver("local-test", items) { rings++ }
    private val port = receiver.start(0)
    private val client = OkHttpClient()
    private val door = """{"type":"status","title":"Back door","message":"locked","id":"door","icon":"mdi:lock","hideTitle":true,"hideOnMedia":true}"""

    @After fun close() = receiver.stop()

    private fun request(
        method: String, path: String, code: Int, body: String? = null, token: String = "local-test",
    ): String {
        val request = Request.Builder().url("http://127.0.0.1:$port$path")
            .header("X-Token", token)
            .method(method, body?.toRequestBody("application/json".toMediaType())).build()
        return client.newCall(request).execute().use {
            assertEquals(code, it.code)
            it.body.string()
        }
    }

    @Test fun doorbellIsAuthenticatedAndNeverAcceptsACameraFromThePush() {
        val push = """{"type":"doorbell","url":"file:///ignored"}"""
        request("POST", "/notify", 403, push, "wrong")
        assertEquals(0, rings)
        request("POST", "/notify", 200, push)
        assertEquals(1, rings)
        assertTrue(items.value.isEmpty())
        assertFalse(validCamera("file:///camera"))
        assertTrue(validCamera("https://door.local/live.m3u8"))
    }

    @Test fun setupAndAuthorization() {
        request("GET", "/health", 200, token = "")
        request("GET", "/active", 403, token = "")
        request("GET", "/active", 200)
        request("POST", "/notify", 403, door, "other")
        request("DELETE", "/active", 403, token = "")
        assertTrue(items.value.isEmpty())
    }

    @Test fun perchPaintRefreshAndDismiss() {
        request("POST", "/notify", 200, door)
        val item = items.value.single()
        assertFalse(item.showTitle)
        assertTrue(item.hideOnMedia)
        assertEquals("locked", item.state)
        request("POST", "/notify", 200, door.replace("locked", "unlocked"))
        assertEquals("unlocked", items.value.single().state)
        assertTrue(request("GET", "/active", 200).contains("Back door"))
        request("DELETE", "/notify/door", 200)
        assertTrue(items.value.isEmpty())
        request("POST", "/notify", 200, door)
        request("DELETE", "/active", 200)
        assertTrue(items.value.isEmpty())
    }

    @Test fun rejectsOtherNotificationsAndInvalidBodies() {
        request("POST", "/notify", 400, door.replace("status", "card"))
        request("POST", "/notify", 400, "{")
        request("POST", "/notify", 400, "X".repeat(65537))
        assertTrue(items.value.isEmpty())
    }

    @Test fun temporaryStatusesHaveBoundedLifetimesAndTint() {
        val push = StatusPush(type = "status", title = "Alert", severity = "critical", timeout = 2)
        assertEquals(2000L, push.duration)
        assertEquals(86400000L, push.copy(timeout = Long.MAX_VALUE).duration)
        assertEquals(1000L, push.copy(timeout = null, timeoutMs = 3).duration)
        assertEquals(0xffff8079.toInt(), push.indicator().color)
        assertEquals(0xff118833.toInt(), push.copy(color = "#118833").indicator().color)
    }
}
