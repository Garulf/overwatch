package com.garulf.overwatch.youtube.oauth

import com.garulf.overwatch.youtube.youtubeHttpClient
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GoogleDeviceAuthTest {
    private val server = MockWebServer()
    private lateinit var auth: GoogleDeviceAuth
    private val client = GoogleOAuthClient("test-client-id", "test-client-secret")

    @Before
    fun setUp() {
        server.start()
        auth = GoogleDeviceAuth(http = { youtubeHttpClient() }, base = server.url("/"))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun enqueue(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    private fun error(name: String, code: Int = 400) = enqueue("""{"error":"$name","error_description":"x"}""", code)

    private fun form(body: String): Map<String, String> =
        body.split('&').associate { pair ->
            val (k, v) = pair.split('=', limit = 2)
            java.net.URLDecoder.decode(k, "UTF-8") to java.net.URLDecoder.decode(v, "UTF-8")
        }

    @Test
    fun requestCodeSendsClientAndReadonlyScope() = runTest {
        enqueue(
            """{"device_code":"test-device-code","user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device",
            "expires_in":1800,"interval":5}""",
        )
        val code = auth.requestCode(client)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/device/code", request.requestUrl!!.encodedPath)
        val sent = form(request.body.readUtf8())
        assertEquals("test-client-id", sent["client_id"])
        assertEquals("https://www.googleapis.com/auth/youtube.readonly", sent["scope"])
        assertFalse(sent.containsKey("client_secret"))
        assertEquals(DeviceCode("test-device-code", "ABCD-EFGH", "https://www.google.com/device", 1800, 5), code)
    }

    @Test
    fun requestCodeDefaultsIntervalToFiveSeconds() = runTest {
        enqueue("""{"device_code":"d","user_code":"u","verification_url":"https://www.google.com/device","expires_in":1800}""")
        assertEquals(5L, auth.requestCode(client).intervalSeconds)
    }

    @Test
    fun invalidClientOnCodeRequestIsRejected() = runTest {
        error("invalid_client", 401)
        assertThrowsSuspend<GoogleClientRejectedException> { auth.requestCode(client) }
    }

    @Test
    fun rateLimitOnCodeRequestIsAnIoFailure() = runTest {
        error("rate_limit_exceeded", 403)
        assertThrowsSuspend<IOException> { auth.requestCode(client) }
    }

    @Test
    fun pollSendsDeviceGrant() = runTest {
        error("authorization_pending", 428)
        auth.poll(client, "test-device-code")
        val sent = form(server.takeRequest().body.readUtf8())
        assertEquals("test-client-id", sent["client_id"])
        assertEquals("test-client-secret", sent["client_secret"])
        assertEquals("test-device-code", sent["device_code"])
        assertEquals("urn:ietf:params:oauth:grant-type:device_code", sent["grant_type"])
    }

    @Test
    fun pollMapsEachError() = runTest {
        error("authorization_pending", 428)
        error("slow_down", 403)
        error("access_denied", 403)
        error("expired_token", 400)
        error("invalid_grant", 400)
        assertEquals(DevicePoll.Pending, auth.poll(client, "d"))
        assertEquals(DevicePoll.SlowDown, auth.poll(client, "d"))
        assertEquals(DevicePoll.Denied, auth.poll(client, "d"))
        assertEquals(DevicePoll.Expired, auth.poll(client, "d"))
        assertEquals(DevicePoll.Expired, auth.poll(client, "d"))
    }

    @Test
    fun pollGrantCarriesTokens() = runTest {
        enqueue("""{"access_token":"test-access","expires_in":3599,"refresh_token":"test-refresh","scope":"s","token_type":"Bearer"}""")
        assertEquals(DevicePoll.Granted(AccessGrant("test-access", 3599, "test-refresh")), auth.poll(client, "d"))
    }

    @Test
    fun pollWithInvalidClientIsRejected() = runTest {
        error("invalid_client", 401)
        assertThrowsSuspend<GoogleClientRejectedException> { auth.poll(client, "d") }
    }

    @Test
    fun pollServerErrorIsIo() = runTest {
        enqueue("oops", 500)
        assertThrowsSuspend<IOException> { auth.poll(client, "d") }
    }

    @Test
    fun refreshSendsRefreshGrant() = runTest {
        enqueue("""{"access_token":"test-access-2","expires_in":3599,"token_type":"Bearer"}""")
        val result = auth.refresh(client, "test-refresh")
        val sent = form(server.takeRequest().body.readUtf8())
        assertEquals("refresh_token", sent["grant_type"])
        assertEquals("test-refresh", sent["refresh_token"])
        assertEquals("test-client-secret", sent["client_secret"])
        assertEquals(TokenRefresh.Ok(AccessGrant("test-access-2", 3599, null)), result)
    }

    @Test
    fun refreshInvalidGrantIsRevoked() = runTest {
        error("invalid_grant", 400)
        assertEquals(TokenRefresh.Revoked, auth.refresh(client, "test-refresh"))
    }

    @Test
    fun refreshServerErrorIsIo() = runTest {
        enqueue("", 503)
        assertThrowsSuspend<IOException> { auth.refresh(client, "test-refresh") }
    }

    @Test
    fun revokePostsToken() = runTest {
        enqueue("{}")
        auth.revoke("test-refresh")
        val request = server.takeRequest()
        assertEquals("/revoke", request.requestUrl!!.encodedPath)
        assertEquals("test-refresh", form(request.body.readUtf8())["token"])
    }

    @Test
    fun revokeOfAnUnknownTokenIsNotAnError() = runTest {
        error("invalid_token", 400)
        auth.revoke("test-refresh")
    }

    @Test
    fun sharedRevocationDistinguishesAnUnknownGrantFromSuccess() = runTest {
        error("invalid_token", 400)
        enqueue("{}")
        assertFalse(auth.revokeSharedGrant("old"))
        assertTrue(auth.revokeSharedGrant("active"))
    }

    @Test
    fun revokeRejectsJsonErrorsOtherThanAnUnknownGrant() = runTest {
        error("invalid_client", 401)
        error("rate_limit_exceeded", 429)
        error("invalid_token", 503)
        assertThrowsSuspend<IOException> { auth.revoke("test-refresh") }
        assertThrowsSuspend<IOException> { auth.revokeSharedGrant("test-refresh") }
        assertThrowsSuspend<IOException> { auth.revokeSharedGrant("test-refresh") }
    }

    @Test
    fun tokenTypesRedact() {
        val text = DeviceCode("test-device-code", "ABCD-EFGH", "u", 1, 1).toString() +
            AccessGrant("test-access", 1, "test-refresh").toString()
        assertFalse(text.contains("test-device-code"))
        assertFalse(text.contains("test-access"))
        assertFalse(text.contains("test-refresh"))
        assertTrue(text.contains("ABCD-EFGH"))
    }

    @Test
    fun unreadableGrantIsIo() = runTest {
        enqueue("""{"expires_in":3599}""")
        assertThrowsSuspend<IOException> { auth.poll(client, "d") }
    }
}

internal suspend inline fun <reified T : Throwable> assertThrowsSuspend(block: suspend () -> Unit) {
    val thrown = try {
        block()
        null
    } catch (e: Throwable) {
        e
    }
    assertTrue("expected ${T::class.simpleName}, got $thrown", thrown is T)
}
