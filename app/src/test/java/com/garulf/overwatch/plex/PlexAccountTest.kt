package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.settings.PlexSecrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlexAccountTest {
    private val account = PlexAccount(
        PlexServerConfig("0123456789abcdef0123456789abcdef01234567", "Test Server", emptyList(), null),
        PlexSecrets("test-account-token", "test-server-token"),
    )

    @Test
    fun toStringRedacts() {
        val text = account.toString()
        assertFalse(text.contains("test-account-token"))
        assertFalse(text.contains("test-server-token"))
    }

    @Test
    fun tokenForDefaultProfileIsServerToken() {
        assertEquals("test-server-token", account.tokenFor(DEFAULT_PROFILE))
    }
}
