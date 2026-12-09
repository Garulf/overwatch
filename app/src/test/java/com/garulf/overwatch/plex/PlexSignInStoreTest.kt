package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexSignInStoreTest {
    private val server = PlexServerConfig("b", "Server B", listOf("http://192.168.1.10:32400"), null)
    private val secrets = PlexSecrets("test-account-token", "test-server-token")

    @Test
    fun serverIsClearedBeforeNewTokensAreWritten() = runTest {
        val writes = mutableListOf<String>()
        storePlexSignIn(
            server, secrets,
            setServer = { writes += if (it == null) "server:null" else "server:${it.machineId}" },
            setSecrets = { writes += "secrets" },
        )
        assertEquals(listOf("server:null", "secrets", "server:b"), writes)
    }
}
