package com.garulf.overwatch.plex.companion

import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.plex.player.BuiltInState
import com.garulf.overwatch.profile.OWNER_PROFILE
import java.net.InetAddress
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionTest {
    private val identity = CompanionIdentity("tv", "Den & \"TV\"\r\n", "1.2")
    private val scope = CoroutineScope(Dispatchers.IO)
    private val commands = mutableListOf<PlaybackCommand>()
    private var current: BuiltInState? = null
    private val routes = CompanionRoutes(scope, identity, "server", listOf("http://192.168.1.5:32400"), { current }) {
        commands.add(it)
    }
    private val play = mapOf("machineIdentifier" to "server", "key" to "/library/metadata/42")
    private val controller = mapOf("x-plex-client-identifier" to "phone")

    @After fun close() = scope.cancel()

    private fun request(
        path: String,
        params: Map<String, String> = emptyMap(),
        headers: Map<String, String> = controller,
        address: String = "192.168.1.10",
        method: String = "GET",
    ) = routes.handle(Request(method, path, params, headers, InetAddress.getByName(address))).response

    private fun xml(text: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(text.byteInputStream()).documentElement

    @Test fun directAnnouncementsOnlyGoToLocalServerAddresses() {
        val candidates = listOf(
            "http://192.168.1.5:32400", "https://192.168.1.5", "https://example.org",
            "http://127.0.0.1", "http://203.0.113.1", "invalid",
        )
        assertEquals(listOf("192.168.1.5"), localServers(candidates))
    }

    @Test fun discoveryAndResourcesAgreeOnIdentityAndCapabilities() {
        assertTrue(isPlayerSearch("M-SEARCH * HTTP/1.0"))
        assertTrue(isPlayerSearch("M-SEARCH * HTTP/1.1\r\n\r\n"))
        assertFalse(isPlayerSearch("HTTP/1.0 200 OK\r\n"))
        val response = request("/resources", headers = emptyMap())
        assertEquals(200, response.status)
        val player = xml(response.body).getElementsByTagName("Player").item(0).attributes
        assertEquals("Overwatch (Den & \"TV\")", player.getNamedItem("title").nodeValue)
        for (line in listOf("HELLO * HTTP/1.0", "HTTP/1.0 200 OK", "BYE * HTTP/1.0")) {
            val msg = identity.advertisement(line, 12345).decodeToString()
            assertTrue(msg.startsWith("$line\r\nContent-Type: plex/media-player\r\n"))
            assertTrue(msg.contains("\r\nPort: 12345\r\n"))
            assertTrue(msg.contains("Resource-Identifier: ${player.getNamedItem("machineIdentifier").nodeValue}\r\n"))
            assertTrue(msg.contains("Protocol-Capabilities: ${player.getNamedItem("protocolCapabilities").nodeValue}\r\n"))
            assertTrue(msg.endsWith("\r\n\r\n"))
        }
    }

    @Test fun playUsesOnlyTheLocalLibraryKeyAndOffset() {
        val params = play + mapOf("address" to "elsewhere", "token" to "secret", "offset" to "42700")
        assertEquals(200, request("/player/playback/playMedia", params).status)
        assertEquals(200, request("/player/playback/playMedia", play).status)
        assertEquals(200, request("/player/playback/seekTo", mapOf("offset" to "9000")).status)
        assertEquals(200, request("/player/playback/pause").status)
        assertEquals(200, request("/player/playback/play").status)
        assertEquals(200, request("/player/playback/stop").status)
        assertEquals(
            listOf(
                PlaybackCommand.Open("42", 42700), PlaybackCommand.Open("42", 0), PlaybackCommand.Seek(9000),
                PlaybackCommand.Action.PAUSE, PlaybackCommand.Action.PLAY, PlaybackCommand.Action.STOP,
            ),
            commands,
        )
    }

    @Test fun otherServersAndMalformedRequestsNeverControlThePlayer() {
        val path = "/player/playback/playMedia"
        for (change in listOf(
            "machineIdentifier" to "other", "type" to "music", "key" to "/library/metadata/../1",
            "key" to "https://example.org", "offset" to "-1", "offset" to "abc",
        )) assertEquals(400, request(path, play + change).status)
        assertEquals(400, request(path, play - "machineIdentifier").status)
        assertEquals(400, request("/player/playback/seekTo").status)
        assertEquals(404, request(path, play, controller + ("x-plex-target-client-identifier" to "other")).status)
        assertEquals(403, request(path, play, address = "203.0.113.1").status)
        assertEquals(400, request(path, play, headers = emptyMap()).status)
        assertEquals(403, request(path, play, controller + ("origin" to "https://example.org")).status)
        assertEquals(400, request("/player/timeline/subscribe", mapOf("port" to "80")).status)
        scope.cancel()
        assertEquals(403, request(path, play).status)
        assertTrue(commands.isEmpty())
    }

    @Test fun plexWebCanProbeAndPollFromTheServerOrigin() {
        val origin = "http://192.168.1.5:32400"
        val headers = mapOf("origin" to origin)
        val preflight = request("/resources", headers = headers, method = "OPTIONS")
        assertEquals(origin, preflight.extraHeaders["Access-Control-Allow-Origin"])
        val poll = request("/player/timeline/poll", mapOf("X-Plex-Client-Identifier" to "web"), headers)
        assertEquals("tv", poll.extraHeaders["X-Plex-Client-Identifier"])
        assertEquals("navigation", xml(poll.body).getAttribute("location"))
    }

    @Test fun timelinesReportActualStateAndSeparateControllerCommands() {
        val path = "/player/timeline/poll"
        request("/player/playback/playMedia", play + ("commandID" to "9"))
        current = BuiltInState("private", OWNER_PROFILE, "42", null, "Film", 90000, 12345, true, false)
        val poll = request(path)
        assertFalse(poll.body.contains("private"))
        val container = xml(poll.body)
        assertEquals("9", container.getAttribute("commandID"))
        val video = container.getElementsByTagName("Timeline").item(0).attributes
        assertEquals("playing", video.getNamedItem("state").nodeValue)
        assertEquals("12345", video.getNamedItem("time").nodeValue)
        assertEquals("90000", video.getNamedItem("duration").nodeValue)
        assertEquals("/library/metadata/42", video.getNamedItem("key").nodeValue)
        assertEquals("server", video.getNamedItem("machineIdentifier").nodeValue)
        current = current!!.copy(playing = false)
        val second = request(path, headers = mapOf("x-plex-client-identifier" to "other"))
        assertEquals("0", xml(second.body).getAttribute("commandID"))
        assertTrue(second.body.contains("""state="paused""""))
        current = null
        assertTrue(request(path).body.contains("""type="video" state="stopped""""))
    }
}
