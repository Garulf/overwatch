package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets
import org.junit.Assert.assertEquals
import org.junit.Test

class RedactTest {
    private val secrets = PlexSecrets("test-account-token", "test-server-token")

    @Test
    fun removesBothTokens() {
        val line = "GET /x with test-account-token and test-server-token and test-server-token"
        assertEquals("GET /x with *** and *** and ***", redact(line, secrets))
    }

    @Test
    fun withoutSecretsTextIsUnchanged() {
        assertEquals("GET /x", redact("GET /x", null))
    }
}
