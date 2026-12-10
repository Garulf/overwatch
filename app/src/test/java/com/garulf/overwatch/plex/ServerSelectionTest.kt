package com.garulf.overwatch.plex

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerSelectionTest {
    private val machineId = "0123456789abcdef0123456789abcdef01234567"
    private val json = Json { ignoreUnknownKeys = true }
    private val resources: List<PlexResource> = json.decodeFromString(
        ListSerializer(PlexResource.serializer()),
        checkNotNull(javaClass.getResource("/plex/resources.json")).readText(),
    )

    @Test
    fun onlyOwnedServers() {
        val owned = ownedServers(resources)
        assertEquals(listOf("Test Server"), owned.map { it.name })
    }

    @Test
    fun candidatesInPinnedOrder() {
        assertEquals(
            listOf(
                "https://192-168-1-10.$machineId.plex.direct:32400",
                "http://192.168.1.10:32400",
                "https://203-0-113-5.$machineId.plex.direct:32400",
                "https://203-0-113-9.$machineId.plex.direct:8443",
            ),
            connectionCandidates(ownedServers(resources).single()),
        )
    }

    @Test
    fun ipv6Dropped() {
        val resource = PlexResource(
            provides = "server",
            owned = true,
            connections = listOf(
                PlexConnection("http", "2001:db8::1", 32400, "http://[2001:db8::1]:32400", local = false, relay = false),
                PlexConnection("http", "192.168.1.10", 32400, "http://192.168.1.10:32400", local = true, relay = false),
            ),
        )
        assertEquals(listOf("http://192.168.1.10:32400"), connectionCandidates(resource))
    }

    @Test
    fun plainHttpOnlyForPrivateAddresses() {
        val resource = PlexResource(
            provides = "server",
            owned = true,
            connections = listOf(
                PlexConnection("http", "203.0.113.5", 32400, "http://203.0.113.5:32400", local = true),
                PlexConnection("http", "169.254.1.2", 32400, "http://169.254.1.2:32400", local = true),
                PlexConnection("http", "172.20.0.4", 32400, "http://172.20.0.4:32400", local = true),
                PlexConnection("http", "172.32.0.4", 32400, "http://172.32.0.4:32400", local = true),
                PlexConnection("http", "10.0.0.2", 32400, "http://10.0.0.2:32400", local = false),
            ),
        )
        assertEquals(
            listOf("http://169.254.1.2:32400", "http://172.20.0.4:32400"),
            connectionCandidates(resource),
        )
    }

    @Test
    fun toServerConfigKeepsAllCandidates() {
        val resource = ownedServers(resources).single()
        val config = resource.toServerConfig("http://192.168.1.10:32400")
        assertEquals(machineId, config.machineId)
        assertEquals("Test Server", config.name)
        assertEquals(connectionCandidates(resource), config.connections)
        assertEquals("http://192.168.1.10:32400", config.preferredUri)
    }

    @Test
    fun serverAccessTokenIgnoresOwned() {
        val homeUser: List<PlexResource> = json.decodeFromString(
            ListSerializer(PlexResource.serializer()),
            checkNotNull(javaClass.getResource("/plex/resources-home-user.json")).readText(),
        )
        assertEquals("test-server-token-2", serverAccessToken(homeUser, machineId))
        assertEquals(null, serverAccessToken(homeUser, "other-machine"))
    }
}
