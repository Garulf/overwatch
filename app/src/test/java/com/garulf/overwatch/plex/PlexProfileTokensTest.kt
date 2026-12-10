package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Test

class PlexProfileTokensTest {
    private val stored = PlexProfileTokens("test-uuid-2", "test-user-token", null)
    private val all = mapOf("p00000001" to stored)

    @Test
    fun derivedTokenIsSavedForTheSameUserToken() {
        val updated = withDerivedServerToken(all, "p00000001", "test-user-token", "test-server-token-2")
        assertEquals("test-server-token-2", updated.getValue("p00000001").serverToken)
    }

    @Test
    fun derivedTokenForAnotherUserTokenIsDropped() {
        assertEquals(all, withDerivedServerToken(all, "p00000001", "test-user-token-old", "test-server-token-2"))
    }

    @Test
    fun unknownProfileIsLeftAlone() {
        assertEquals(all, withDerivedServerToken(all, "p00000002", "test-user-token", "test-server-token-2"))
    }
}
