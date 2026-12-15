package com.garulf.overwatch.youtube.oauth

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeAuthTest {
    private val owner = OWNER_PROFILE
    private val kid = ProfileId("p00000001")
    private val client = GoogleOAuthClient("test-client-id", "test-client-secret")
    private val start = 1_796_828_400_000L

    private class Harness(
        val api: FakeGoogleAuth,
        val clientFlow: MutableStateFlow<GoogleOAuthClient?>,
        val accounts: MutableStateFlow<Map<String, YouTubeAccount>>,
        val auth: YouTubeAuth,
        var now: Long,
    )

    private fun harness(
        accounts: Map<String, YouTubeAccount> = emptyMap(),
        paired: Boolean = false,
        beforeWrite: (MutableStateFlow<Map<String, YouTubeAccount>>) -> Unit = {},
    ): Harness {
        val api = FakeGoogleAuth()
        val clientFlow = MutableStateFlow<GoogleOAuthClient?>(client)
        val store = MutableStateFlow(accounts)
        lateinit var h: Harness
        val auth = YouTubeAuth(
            api = api,
            client = clientFlow,
            accounts = store,
            updateAccounts = { transform ->
                beforeWrite(store)
                store.update(transform)
            },
            keepSharedGrant = { paired },
            clock = { h.now },
        )
        h = Harness(api, clientFlow, store, auth, start)
        return h
    }

    private fun account(token: String?, title: String? = "Test Channel") = YouTubeAccount(token, title, start)

    @Test
    fun withoutAnAccountTheProfileIsNotSignedIn() = runTest {
        assertEquals(AccessResult.NotSignedIn, harness().auth.accessToken(owner))
    }

    @Test
    fun withoutAClientNothingIsRequested() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh")))
        h.clientFlow.value = null
        assertEquals(AccessResult.NoClient, h.auth.accessToken(owner))
        assertEquals(emptyList<String>(), h.api.refreshCalls)
    }

    @Test
    fun revokedAccountNeedsSignIn() = runTest {
        val h = harness(mapOf(owner.value to account(null)))
        assertEquals(AccessResult.NeedsSignIn, h.auth.accessToken(owner))
    }

    @Test
    fun accessTokenIsCachedUntilItNearlyExpires() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh")))
        assertEquals(AccessResult.Ok("access-for-test-refresh"), h.auth.accessToken(owner))
        h.now += 3_000_000
        h.auth.accessToken(owner)
        assertEquals(1, h.api.refreshCalls.size)
        h.now += 560_000
        h.auth.accessToken(owner)
        assertEquals(2, h.api.refreshCalls.size)
    }

    @Test
    fun eachProfileUsesItsOwnRefreshToken() = runTest {
        val h = harness(mapOf(owner.value to account("owner-refresh"), kid.value to account("kid-refresh")))
        assertEquals(AccessResult.Ok("access-for-owner-refresh"), h.auth.accessToken(owner))
        assertEquals(AccessResult.Ok("access-for-kid-refresh"), h.auth.accessToken(kid))
        assertEquals(AccessResult.Ok("access-for-owner-refresh"), h.auth.accessToken(owner))
        assertEquals(listOf("owner-refresh", "kid-refresh"), h.api.refreshCalls)
    }

    @Test
    fun invalidateForcesARefresh() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh")))
        h.auth.accessToken(owner)
        h.auth.invalidate(owner)
        h.auth.accessToken(owner)
        assertEquals(2, h.api.refreshCalls.size)
    }

    @Test
    fun invalidGrantMarksTheProfileSignedOutButKeepsTheTitle() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh"), kid.value to account("kid-refresh")))
        h.api.refreshes["test-refresh"] = TokenRefresh.Revoked
        assertEquals(AccessResult.NeedsSignIn, h.auth.accessToken(owner))
        val stored = h.accounts.value.getValue(owner.value)
        assertNull(stored.refreshToken)
        assertEquals("Test Channel", stored.accountTitle)
        assertEquals("kid-refresh", h.accounts.value.getValue(kid.value).refreshToken)
    }

    @Test(expected = IOException::class)
    fun networkFailureOnRefreshIsThrown() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh")))
        h.api.refreshFailsWithIo = true
        h.auth.accessToken(owner)
    }

    @Test
    fun signedInStoresTheRefreshTokenAndUsesTheGrantedAccessToken() = runTest {
        val h = harness()
        h.auth.signedIn(kid, AccessGrant("granted-access", 3600, "new-refresh"), "Kid Channel")
        assertEquals(YouTubeAccount("new-refresh", "Kid Channel", start), h.accounts.value[kid.value])
        assertEquals(AccessResult.Ok("granted-access"), h.auth.accessToken(kid))
        assertEquals(emptyList<String>(), h.api.refreshCalls)
    }

    @Test
    fun reSignInReplacesTheCachedToken() = runTest {
        val h = harness(mapOf(owner.value to account("old-refresh")))
        h.auth.accessToken(owner)
        h.auth.signedIn(owner, AccessGrant("fresh-access", 3600, "new-refresh"), null)
        assertEquals(AccessResult.Ok("fresh-access"), h.auth.accessToken(owner))
    }

    @Test
    fun signOutRevokesAndForgetsOnlyThatProfile() = runTest {
        val h = harness(mapOf(owner.value to account("owner-refresh"), kid.value to account("kid-refresh")))
        h.auth.accessToken(kid)
        h.auth.signOut(kid)
        assertEquals(listOf("kid-refresh"), h.api.revoked)
        assertEquals(setOf(owner.value), h.accounts.value.keys)
        assertEquals(AccessResult.NotSignedIn, h.auth.accessToken(kid))
    }

    @Test
    fun signOutForgetsEvenWhenRevokeFails() = runTest {
        val h = harness(mapOf(kid.value to account("kid-refresh")))
        h.api.revokeFails = true
        h.auth.signOut(kid)
        assertEquals(emptyMap<String, YouTubeAccount>(), h.accounts.value)
    }

    @Test
    fun signOutOfARevokedAccountSendsNothing() = runTest {
        val h = harness(mapOf(kid.value to account(null)))
        h.auth.signOut(kid)
        assertEquals(emptyList<String>(), h.api.revoked)
        assertEquals(emptyMap<String, YouTubeAccount>(), h.accounts.value)
    }

    @Test
    fun recordSyncKeepsTheToken() = runTest {
        val h = harness(mapOf(owner.value to account("test-refresh")))
        h.auth.recordSync(owner, start + 5)
        assertEquals(account("test-refresh").copy(lastSyncAt = start + 5), h.accounts.value[owner.value])
        h.auth.recordSync(kid, start + 5)
        assertFalse(h.accounts.value.containsKey(kid.value))
    }

    @Test
    fun okResultRedacts() {
        assertFalse(AccessResult.Ok("secret-access").toString().contains("secret-access"))
    }

    @Test
    fun signOutForgetsBeforeItRevokes() = runTest {
        val h = harness(mapOf(kid.value to account("kid-refresh")))
        var storedDuringRevoke: Map<String, YouTubeAccount>? = null
        h.api.onRevoke = { storedDuringRevoke = h.accounts.value }
        h.auth.signOut(kid)
        assertEquals(emptyMap<String, YouTubeAccount>(), storedDuringRevoke)
    }

    @Test
    fun forgetReturnsTheTokenWithoutRevoking() = runTest {
        val h = harness(mapOf(kid.value to account("kid-refresh")))
        assertEquals("kid-refresh", h.auth.forget(kid))
        assertEquals(emptyList<String>(), h.api.revoked)
        assertEquals(emptyMap<String, YouTubeAccount>(), h.accounts.value)
        assertNull(h.auth.forget(kid))
    }

    @Test
    fun signingInAgainRevokesTheOldGrant() = runTest {
        val h = harness(mapOf(owner.value to account("old-refresh"), kid.value to account(null)))
        h.auth.signedIn(owner, AccessGrant("a", 3600, "new-refresh"), null)
        h.auth.signedIn(owner, AccessGrant("a", 3600, "new-refresh"), null)
        h.auth.signedIn(kid, AccessGrant("a", 3600, "kid-refresh"), null)
        assertEquals(listOf("old-refresh"), h.api.revoked)
    }

    @Test
    fun pairedSignInAndLocalSignOutKeepTheSharedGrantAlive() = runTest {
        val h = harness(mapOf(owner.value to account("old")), paired = true)
        h.auth.signedIn(owner, AccessGrant("new-access", 3600, "new"), "New")
        assertEquals("new", h.accounts.value[owner.value]?.refreshToken)
        h.auth.signOut(owner)
        assertFalse(h.accounts.value.containsKey(owner.value))
        assertEquals(emptyList<String>(), h.api.revoked)
    }

    @Test
    fun revokedRefreshCannotClearACredentialReplacedDuringTheRequest() = runTest {
        val h = harness(mapOf(owner.value to account("old")))
        h.api.refreshes["old"] = TokenRefresh.Revoked
        h.api.onRefresh = { if (it == "old") h.accounts.value = mapOf(owner.value to account("replacement")) }
        assertEquals(AccessResult.Ok("access-for-replacement"), h.auth.accessToken(owner))
        assertEquals(account("replacement"), h.accounts.value[owner.value])
    }

    @Test
    fun revokedRefreshChecksTheGrantAgainInsideTheWrite() = runTest {
        val h = harness(mapOf(owner.value to account("old"))) { store ->
            store.value = mapOf(owner.value to account("replacement"))
        }
        h.api.refreshes["old"] = TokenRefresh.Revoked
        assertEquals(AccessResult.Ok("access-for-replacement"), h.auth.accessToken(owner))
        assertEquals(account("replacement"), h.accounts.value[owner.value])
    }

    @Test
    fun successfulRefreshAfterPeerSignOutDoesNotKeepAnAccessToken() = runTest {
        val h = harness(mapOf(owner.value to account("old")))
        h.api.onRefresh = { h.accounts.value = emptyMap() }
        assertEquals(AccessResult.NotSignedIn, h.auth.accessToken(owner))
        h.api.onRefresh = {}
        h.accounts.value = mapOf(owner.value to account("old"))
        h.auth.accessToken(owner)
        assertEquals(listOf("old", "old"), h.api.refreshCalls)
    }

    @Test
    fun removingTheClientDisablesCachedAccess() = runTest {
        val h = harness(mapOf(owner.value to account("existing")))
        h.auth.accessToken(owner)
        h.clientFlow.value = null
        assertEquals(AccessResult.NoClient, h.auth.accessToken(owner))
    }
}
