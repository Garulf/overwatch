package com.garulf.overwatch.ha

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HomeAssistantClientTest {
    private val server = MockWebServer()
    private lateinit var client: HomeAssistantClient
    private val access = "temporary-test-value"

    @Before
    fun setUp() {
        server.start()
        client = HomeAssistantClient(server.url("/ha/").toString(), access)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun registry(reject: Boolean = false) {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"type":"auth_required"}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val request = Json.parseToJsonElement(text).jsonObject
                val result = when (request.text("type")) {
                    "auth" -> {
                        val valid = !reject && request.text("access_token") == access
                        webSocket.send(if (valid) """{"type":"auth_ok"}""" else """{"type":"auth_invalid"}""")
                        return
                    }
                    "config/area_registry/list" ->
                        """[{"area_id":"a","name":"Bedroom"},{"area_id":"b","name":"Kitchen"}]"""
                    "config/device_registry/list" -> """[{"id":"hub","area_id":"a"}]"""
                    "config/entity_registry/list_for_display" ->
                        """{"entities":[{"ei":"light.desk","di":"hub"},{"ei":"fan.ceiling","di":"hub","ai":"b"},
                            {"ei":"switch.internal","ec":0},{"ei":"switch.hidden","hb":true}]}"""
                    else -> "null"
                }
                webSocket.send("""{"type":"result","id":${request["id"]},"success":true,"result":$result}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }
        }))
    }

    @Test
    fun usesAuthenticatedMetadataAndRefreshesOnlyTheStates() = runTest {
        registry()
        server.enqueue(MockResponse().setBody(
            """[
                {"entity_id":"light.desk","state":"on","attributes":{"friendly_name":"Desk","brightness":166}},
                {"entity_id":"fan.ceiling","state":"on","attributes":{"supported_features":1,"percentage":33,"percentage_step":33.33}},
                {"entity_id":"input_boolean.night","state":"unavailable","attributes":{}},
                {"entity_id":"scene.movie_night","state":"unknown","attributes":{}},
                {"entity_id":"switch.internal","state":"on","attributes":{}},
                {"entity_id":"switch.hidden","state":"on","attributes":{}},
                {"entity_id":"sensor.temperature","state":"22","attributes":{}}
            ]""",
        ))
        server.enqueue(MockResponse().setBody(
            """[{"entity_id":"light.desk","state":"off","attributes":{"supported_color_modes":["brightness"]}}]""",
        ))

        val devices = client.load()
        assertEquals(4, devices.size)
        assertEquals(HaEntity("light.desk", "Desk", "Bedroom", HaKind.LIGHT, on = true, level = 65), devices[0])
        assertEquals(HaEntity("fan.ceiling", "ceiling", "Kitchen", HaKind.FAN, on = true, level = 33, fanSpeeds = 3), devices[1])
        val fan = devices[1]
        assertEquals(listOf(33, 66, 100, 100), listOf(0, 33, 66, 100).map { fan.adjacentLevel(it, 1) })
        assertEquals(listOf(66, 33, 0, 0), listOf(100, 66, 33, 0).map { fan.adjacentLevel(it, -1) })
        assertFalse(devices[2].available)
        assertEquals(HaEntity("scene.movie_night", "movie night", "Other", HaKind.SCENE), devices[3])
        val updated = client.load().single()
        assertEquals("Bedroom", updated.room)
        assertEquals(0, updated.level)
        assertEquals(3, server.requestCount)
        assertEquals("/ha/api/websocket", server.takeRequest().path)
        repeat(2) {
            val request = server.takeRequest()
            assertEquals("/ha/api/states", request.path)
            assertEquals("Bearer $access", request.getHeader("Authorization"))
        }
    }

    @Test
    fun includesOnlyWindowCoveringsAndLevelsSupportedByTheDevice() = runTest {
        registry()
        server.enqueue(MockResponse().setBody(
            """[
                {"entity_id":"cover.gate","state":"closed","attributes":{"device_class":"gate"}},
                {"entity_id":"cover.garage","state":"closed","attributes":{"device_class":"garage"}},
                {"entity_id":"cover.unknown","state":"open","attributes":{}},
                {"entity_id":"cover.window","state":"open","attributes":{"device_class":"blind","supported_features":7,"current_position":40}},
                {"entity_id":"cover.simple","state":"open","attributes":{"device_class":"shade","supported_features":3,"current_position":100}},
                {"entity_id":"light.binary","state":"off","attributes":{"supported_color_modes":["onoff"]}},
                {"entity_id":"fan.simple","state":"off","attributes":{"supported_features":48}},
                {"entity_id":"light.unavailable","state":"unknown","attributes":{}}
            ]""",
        ))
        val devices = client.load()
        assertEquals(listOf("cover.window", "cover.simple", "light.binary", "fan.simple", "light.unavailable"), devices.map { it.id })
        assertEquals(listOf(40, null, null, null, null), devices.map { it.level })
        assertFalse(devices.last().available)
    }

    @Test
    fun sendsOnlyOneServiceCallToTheSelectedEntity() = runTest {
        suspend fun checkAction(device: HaEntity, path: String, level: Int? = null, arg: String? = null) {
            server.enqueue(MockResponse().setBody("[]"))
            client.execute(device, level)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/ha/api/services/$path", request.path)
            assertEquals("Bearer $access", request.getHeader("Authorization"))
            val data = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals(device.id, data.text("entity_id"))
            assertEquals(if (arg == null) 1 else 2, data.size)
            if (arg != null) assertEquals(level.toString(), data.text(arg))
        }
        val lamp = HaEntity("light.desk", "Desk", "Bedroom", HaKind.LIGHT, level = 0)
        val blind = HaEntity("cover.blind", "Blind", "Bedroom", HaKind.COVER, level = 0)
        val fan = HaEntity("fan.ceiling", "Fan", "Bedroom", HaKind.FAN, on = true, level = 25)
        checkAction(lamp, "light/turn_on", 45, "brightness_pct")
        checkAction(lamp, "light/turn_off", 0)
        checkAction(blind, "cover/open_cover")
        checkAction(blind.copy(on = true), "cover/close_cover")
        checkAction(blind, "cover/set_cover_position", 0, "position")
        checkAction(fan, "fan/set_percentage", 50, "percentage")
        checkAction(fan.copy(on = false), "fan/turn_on", 50, "percentage")
        checkAction(HaEntity("switch.strip", "Strip", "Patio", HaKind.SWITCH, on = true), "switch/turn_off")
        checkAction(HaEntity("input_boolean.night", "Night", "Hall", HaKind.SWITCH), "input_boolean/turn_on")
        checkAction(HaEntity("scene.movie", "Movie", "Den", HaKind.SCENE), "scene/turn_on")
    }

    @Test
    fun invalidConfigurationAndCommandsCannotInjectAddressesOrHeaders() {
        assertEquals("https://ha.example/house", homeAssistantAddress(" HTTPS://ha.example:443/house/ "))
        for (bad in listOf("house", "ftp://house", "https://user:pass@house", "https://house/?token=secret", "https://house/#x")) {
            val failure = assertThrows(HaFailure::class.java) { homeAssistantAddress(bad) }
            assertFalse(failure.reason.contains("secret"))
        }
        assertThrows(HaFailure::class.java) { HomeAssistantClient(client.address, "x\r\nOther: value") }
        val lamp = HaEntity("light.test", "Lamp", "Den", HaKind.LIGHT, level = 0)
        assertThrows(HaFailure::class.java) { lamp.command(101) }
        assertThrows(HaFailure::class.java) { lamp.copy(id = "switch.other").command(null) }
        assertThrows(HaFailure::class.java) { lamp.copy(id = "../other").command(null) }
        assertThrows(HaFailure::class.java) { lamp.copy(available = false).command(null) }
        assertFalse(client.toString().contains(access))
    }

    @Test
    fun invalidStateResponsesAndRetryHintsFailWithoutReplayingCommands() = runTest {
        registry()
        server.enqueue(MockResponse().setBody("""{"message":"$access"}"""))
        val malformed = runCatching { client.load() }.exceptionOrNull()
        assertTrue(malformed is HaFailure)
        assertFalse(malformed!!.message!!.contains(access))
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        server.enqueue(MockResponse().setBody("[]"))
        val scene = HaEntity("scene.night", "Night", "Den", HaKind.SCENE)
        val failure = runCatching { client.execute(scene) }.exceptionOrNull()
        assertTrue(failure is HaFailure)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun failedAuthenticationAndRedirectsNeverLeakTheAccessToken() = runTest {
        registry(reject = true)
        val auth = runCatching { client.load() }.exceptionOrNull()
        assertTrue(auth is HaFailure)
        assertFalse(auth!!.message!!.contains(access))
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", "/forbidden").setBody(access))
        val failure = runCatching { client.execute(HaEntity("switch.desk", "Desk", "Room", HaKind.SWITCH)) }.exceptionOrNull()
        assertTrue(failure is HaFailure)
        assertFalse(failure!!.message!!.contains(access))
        assertEquals(2, server.requestCount)
    }
}
