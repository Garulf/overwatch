package com.garulf.overwatch.plex

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlexTvClientTest {
    private val server = MockWebServer()
    private val now = 1_800_000_000_000L
    private lateinit var client: PlexTvClient

    @Before
    fun setUp() {
        server.start()
        client = PlexTvClient(
            http = OkHttpClient(),
            headers = { PlexHeaders("00000000-0000-4000-8000-000000000000", "0.1.0", "14", "Test TV") },
            base = server.url("/"),
            clock = { now },
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/plex/$name")).readText()

    private fun enqueue(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test
    fun createPinHasNoStrongAndAllHeaders() = runTest {
        enqueue(fixture("pin-created.json"))
        client.createPin()
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v2/pins", request.requestUrl?.encodedPath)
        assertNull(request.requestUrl?.queryParameter("strong"))
        assertEquals("application/json", request.getHeader("Accept"))
        assertEquals("00000000-0000-4000-8000-000000000000", request.getHeader("X-Plex-Client-Identifier"))
        assertEquals("Overwatch", request.getHeader("X-Plex-Product"))
        assertEquals("0.1.0", request.getHeader("X-Plex-Version"))
        assertEquals("Android", request.getHeader("X-Plex-Platform"))
        assertEquals("14", request.getHeader("X-Plex-Platform-Version"))
        assertEquals("Test TV", request.getHeader("X-Plex-Device"))
        assertEquals("Overwatch (Test TV)", request.getHeader("X-Plex-Device-Name"))
        assertNull(request.getHeader("X-Plex-Token"))
    }

    @Test
    fun createPinParsesCodeAndExpiry() = runTest {
        enqueue(fixture("pin-created.json"))
        val pin = client.createPin()
        assertEquals("ABCD", pin.code)
        assertEquals(1234567890L, pin.id)
        assertEquals(Instant.parse("2026-12-09T12:30:00Z").toEpochMilli(), pin.expiresAt)
    }

    @Test
    fun expiryFallsBackToExpiresInThenFifteenMinutes() = runTest {
        enqueue("""{"id":1,"code":"ABCD","expiresIn":60}""")
        assertEquals(now + 60_000, client.createPin().expiresAt)
        enqueue("""{"id":1,"code":"ABCD"}""")
        assertEquals(now + 15 * 60_000, client.createPin().expiresAt)
    }

    @Test
    fun pollPinUnclaimedHasNullToken() = runTest {
        enqueue(fixture("pin-created.json"))
        val pin = client.pollPin(1234567890)
        assertNull(pin.authToken)
        assertEquals("/api/v2/pins/1234567890", server.takeRequest().requestUrl?.encodedPath)
    }

    @Test
    fun pollPinClaimedHasToken() = runTest {
        enqueue(fixture("pin-claimed.json"))
        assertEquals("test-account-token", client.pollPin(1234567890).authToken)
    }

    @Test
    fun resourcesSendsTokenHeaderOnly() = runTest {
        enqueue(fixture("resources.json"))
        val resources = client.resources("test-account-token")
        assertEquals(3, resources.size)
        val request = server.takeRequest()
        assertEquals("test-account-token", request.getHeader("X-Plex-Token"))
        assertFalse(request.requestUrl.toString().contains("test-account-token"))
        assertEquals("1", request.requestUrl?.queryParameter("includeHttps"))
        assertEquals("1", request.requestUrl?.queryParameter("includeRelay"))
        assertEquals("0", request.requestUrl?.queryParameter("includeIPv6"))
    }

    @Test
    fun unauthorizedThrowsTyped() = runTest {
        enqueue("", code = 401)
        val error = assertThrows(PlexUnauthorizedException::class.java) {
            kotlinx.coroutines.runBlocking { client.resources("test-account-token") }
        }
        val message = error.message.orEmpty()
        assertFalse(message.contains("test-account-token"))
        assertFalse(message.contains(server.hostName))
    }

    @Test
    fun serverErrorThrowsIOException() = runTest {
        enqueue("", code = 500)
        val error = assertThrows(IOException::class.java) {
            kotlinx.coroutines.runBlocking { client.createPin() }
        }
        assertFalse(error is PlexUnauthorizedException)
    }

    @Test
    fun unreadableBodyThrowsIOException() = runTest {
        enqueue("<html>")
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { client.createPin() } }
    }

    @Test
    fun pinDtoToStringHidesToken() {
        val dto = PinDto(id = 1, code = "ABCD", authToken = "test-account-token")
        assertFalse(dto.toString().contains("test-account-token"))
    }

    @Test
    fun pinToStringRedactsToken() {
        val text = PlexPin(1, "ABCD", "test-account-token", 5).toString()
        assertFalse(text.contains("test-account-token"))
        assertTrue(text.contains("ABCD"))
    }

    @Test
    fun resourceToStringRedactsToken() = runTest {
        enqueue(fixture("resources.json"))
        val resource = client.resources("test-account-token").first()
        assertNotNull(resource.accessToken)
        assertFalse(resource.toString().contains("test-server-token"))
    }

    @Test
    fun homeUsersParsesObjectAndArray() = runTest {
        enqueue(fixture("home-users.json"))
        val fromObject = client.homeUsers("test-account-token")
        enqueue(fixture("home-users-array.json"))
        val fromArray = client.homeUsers("test-account-token")
        assertEquals(fromObject, fromArray)
        assertEquals(listOf(1001L, 1002L), fromObject.map { it.id })
        assertTrue(fromObject[0].admin)
        assertTrue(fromObject[1].protected)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v2/home/users", request.requestUrl?.encodedPath)
        assertEquals("test-account-token", request.getHeader("X-Plex-Token"))
    }

    @Test
    fun switchSendsPinAndReadsToken() = runTest {
        enqueue(fixture("switch.json"))
        assertEquals("test-user-token", client.switchUser("test-account-token", "test-uuid-2", "1234"))
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v2/home/users/test-uuid-2/switch", request.requestUrl?.encodedPath)
        assertEquals("1234", request.requestUrl?.queryParameter("pin"))
        assertEquals("test-account-token", request.getHeader("X-Plex-Token"))
        assertFalse(request.requestUrl.toString().contains("test-account-token"))
    }

    @Test
    fun switchWithoutPinOmitsParam() = runTest {
        enqueue(fixture("switch.json"))
        client.switchUser("test-account-token", "test-uuid-1", null)
        assertNull(server.takeRequest().requestUrl?.queryParameter("pin"))
    }

    @Test
    fun switchAcceptsAuthenticationToken() = runTest {
        enqueue("""{"authenticationToken":"test-user-token"}""")
        assertEquals("test-user-token", client.switchUser("test-account-token", "test-uuid-1", null))
    }

    @Test
    fun switchWrongPin() = runTest {
        for (code in listOf(401, 403)) {
            enqueue("", code = code)
            assertThrows(PlexPinRejectedException::class.java) {
                kotlinx.coroutines.runBlocking { client.switchUser("test-account-token", "test-uuid-2", "0000") }
            }
        }
    }

    @Test
    fun switchWithoutPinUnauthorized() = runTest {
        enqueue("", code = 401)
        assertThrows(PlexUnauthorizedException::class.java) {
            kotlinx.coroutines.runBlocking { client.switchUser("test-account-token", "test-uuid-1", null) }
        }
    }

    @Test
    fun switchServerErrorIsIOException() = runTest {
        enqueue("", code = 500)
        val error = assertThrows(IOException::class.java) {
            kotlinx.coroutines.runBlocking { client.switchUser("test-account-token", "test-uuid-1", null) }
        }
        assertFalse(error is PlexPinRejectedException || error is PlexUnauthorizedException)
    }
}
