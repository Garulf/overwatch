package com.garulf.overwatch.web

import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.web.pairing.PairedPhone
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebGuardTest {
    private val phone = PairedPhone("ph1", "Phone", 1, 1)
    private val guard = WebGuard(
        verify = { token -> if (token == "good") phone else null },
        ownAddress = { "192.168.1.20" },
    )

    private fun request(
        method: String = "GET",
        path: String = "/api/state",
        remote: InetAddress? = InetAddress.getByName("192.168.1.50"),
        headers: Map<String, String> = mapOf("host" to "192.168.1.20:8754", "cookie" to "ow_phone=good"),
    ) = LocalHttpServer.Request(method, path, emptyMap(), headers, remote)

    private fun check(request: LocalHttpServer.Request) = runBlocking { guard.check(request) }

    private fun Guarded.status() = (this as Guarded.Reject).response.status

    @Test
    fun guestBlocksPairingAndPairedRequestsUntilAProfileIsSelected() = runBlocking {
        var available = false
        val guard = WebGuard({ phone }, available = { available }) { "192.168.1.20" }
        val headers = mapOf("host" to "192.168.1.20", "cookie" to "ow_phone=good", "x-overwatch" to "1")
        assertEquals(403, guard.check(request()).status())
        assertEquals(403, guard.check(request("POST", "/api/pair", headers = headers)).status())
        assertEquals(403, guard.check(request("POST", "/api/write", headers = headers)).status())
        available = true
        assertTrue(guard.check(request()) is Guarded.Ok)
    }

    @Test
    fun publicSourceIs403() {
        val result = check(request(remote = InetAddress.getByName("8.8.8.8")))
        assertEquals(403, result.status())
        assertTrue((result as Guarded.Reject).response.body.contains("Only devices on your home network can use this page."))
    }

    @Test
    fun hostnameHostIs421() {
        assertEquals(421, check(request(headers = mapOf("host" to "evil.example.com", "cookie" to "ow_phone=good"))).status())
    }

    @Test
    fun ipHostWithPortIsOk() {
        assertTrue(check(request(headers = mapOf("host" to "10.0.0.7:8754", "cookie" to "ow_phone=good"))) is Guarded.Ok)
    }

    @Test
    fun postWithoutHeaderIs403() {
        assertEquals(403, check(request(method = "POST")).status())
    }

    @Test
    fun postWithHeaderIsOk() {
        val headers = mapOf("host" to "192.168.1.20", "cookie" to "ow_phone=good", "x-overwatch" to "1")
        assertTrue(check(request(method = "POST", headers = headers)) is Guarded.Ok)
    }

    @Test
    fun missingCookieIs401() {
        val result = check(request(headers = mapOf("host" to "192.168.1.20")))
        assertEquals(401, result.status())
        assertEquals("""{"error":"pair"}""", (result as Guarded.Reject).response.body)
    }

    @Test
    fun unknownCookieIs401() {
        assertEquals(401, check(request(headers = mapOf("host" to "192.168.1.20", "cookie" to "ow_phone=bad"))).status())
    }

    @Test
    fun pairedCookieIsOk() {
        val result = check(request(headers = mapOf("host" to "192.168.1.20", "cookie" to "a=b; ow_phone=good; c=d")))
        assertEquals(phone, (result as Guarded.Ok).phone)
        assertEquals("good", result.token)
    }

    @Test
    fun publicPathsSkipCookie() {
        listOf("/", "/pair", "/app.js", "/app.css", "/api/pair").forEach {
            assertTrue(it, check(request(path = it, headers = mapOf("host" to "192.168.1.20"))) is Guarded.Ok)
        }
    }

    @Test
    fun missingHostIs421() {
        assertEquals(421, check(request(headers = mapOf("cookie" to "ow_phone=good"))).status())
    }

    @Test
    fun missingRemoteIs403() {
        assertEquals(403, check(request(remote = null)).status())
    }

    @Test
    fun putWithoutHeaderIs403() {
        assertEquals(403, check(request(method = "PUT")).status())
        assertEquals(403, check(request(method = "DELETE")).status())
    }

    @Test
    fun lookalikeHostsAre421() {
        listOf("1.2.3.4.evil.com", "1.2.3.4.", "192.168.1.20:", "192.168.1.20:\u0663").forEach {
            assertEquals(it, 421, check(request(headers = mapOf("host" to it, "cookie" to "ow_phone=good"))).status())
        }
    }

    @Test
    fun cgnatSourceIs403() {
        assertEquals(403, check(request(remote = InetAddress.getByName("100.64.0.1"))).status())
    }

    @Test
    fun duplicateCookieWithUnknownFirstIs401() {
        val headers = mapOf("host" to "192.168.1.20", "cookie" to "ow_phone=bad; ow_phone=good")
        assertEquals(401, check(request(headers = headers)).status())
    }
}
