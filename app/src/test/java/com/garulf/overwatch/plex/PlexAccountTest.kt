package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.PlexSecrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals("test-server-token", account.tokenFor(OWNER_PROFILE))
    }

    private val kid = ProfileId("p00000001")
    private val kidLink = PlexUserLink(1002, "test-uuid-2", "Test Kid", false)
    private val adminLink = PlexUserLink(1001, "test-uuid-1", "Test Owner", true)
    private val kidTokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")

    private fun linked(link: PlexUserLink, tokens: PlexProfileTokens? = null) = account.copy(
        links = mapOf(kid.value to link),
        profileTokens = tokens?.let { mapOf(kid.value to it) }.orEmpty(),
    )

    @Test
    fun everyoneReachesPlexAsThemselves() {
        assertEquals("test-account-token", account.accountTokenFor(OWNER_PROFILE))
        assertEquals("test-account-token", linked(adminLink).accountTokenFor(kid))
        assertEquals("test-user-token", linked(kidLink, kidTokens).accountTokenFor(kid))
        assertNull(linked(kidLink).accountTokenFor(kid))
        assertNull(account.accountTokenFor(kid))
    }

    @Test
    fun ownerWithoutLinkUsesAccount() {
        assertEquals("test-server-token", account.tokenFor(OWNER_PROFILE))
        assertFalse(account.usesProfileToken(OWNER_PROFILE))
    }

    @Test
    fun separateAndroidUserNeedsAnExplicitPlexUserEvenForItsLocalOwner() {
        val separate = account.copy(managedSecondary = true)
        assertFalse(separate.isLinked(OWNER_PROFILE))
        assertNull(separate.tokenFor(OWNER_PROFILE))
        val linked = separate.copy(links = mapOf(OWNER_PROFILE.value to kidLink))
        assertNull(linked.tokenFor(OWNER_PROFILE))
        val granted = linked.copy(profileTokens = mapOf(OWNER_PROFILE.value to kidTokens))
        assertEquals(kidTokens.serverToken, granted.tokenFor(OWNER_PROFILE))
        val admin = separate.copy(links = mapOf(OWNER_PROFILE.value to adminLink))
        assertEquals("test-server-token", admin.tokenFor(OWNER_PROFILE))
    }

    @Test
    fun otherWithoutLinkHasNoPlex() {
        assertNull(account.tokenFor(kid))
        assertFalse(account.usesProfileToken(kid))
    }

    @Test
    fun adminLinkUsesAccount() {
        val admin = linked(adminLink, kidTokens)
        assertEquals("test-server-token", admin.tokenFor(kid))
        assertFalse(admin.usesProfileToken(kid))
    }

    @Test
    fun homeUserUsesItsServerToken() {
        val home = linked(kidLink, kidTokens)
        assertEquals("test-server-token-2", home.tokenFor(kid))
        assertTrue(home.usesProfileToken(kid))
    }

    @Test
    fun staleUuidTokenIgnored() {
        val stale = linked(kidLink, kidTokens.copy(userUuid = "test-uuid-1"))
        assertNull(stale.tokenFor(kid))
        assertFalse(stale.usesProfileToken(kid))
    }

    @Test
    fun toStringRedactsProfileTokens() {
        val text = linked(kidLink, kidTokens).toString()
        assertFalse(text.contains("test-user-token"))
        assertFalse(text.contains("test-server-token-2"))
    }
}
