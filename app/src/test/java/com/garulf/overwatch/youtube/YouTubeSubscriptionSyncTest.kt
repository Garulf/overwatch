package com.garulf.overwatch.youtube

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.api.YouTubeDataApi
import com.garulf.overwatch.youtube.api.YouTubeUnauthorizedException
import com.garulf.overwatch.youtube.oauth.FakeGoogleAuth
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeAuth
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeSubscriptionSyncTest {
    private val owner = OWNER_PROFILE
    private val kid = ProfileId("p00000001")
    private val start = 1_796_828_400_000L
    private val c1 = ChannelSeed(ChannelId("UC0000000000000000000001"), "One")
    private val c2 = ChannelSeed(ChannelId("UC0000000000000000000002"), "Two")

    private class FakeData : YouTubeDataApi {
        val byToken = HashMap<String, List<ChannelSeed>>()
        val tokensUsed = mutableListOf<String>()
        var unauthorizedTimes = 0
        var failing = false
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        override suspend fun subscriptions(accessToken: String, limit: Int): List<ChannelSeed> {
            tokensUsed += accessToken
            if (unauthorizedTimes > 0) {
                unauthorizedTimes--
                throw YouTubeUnauthorizedException()
            }
            if (failing) throw IOException("down")
            gate?.await()
            return byToken[accessToken].orEmpty()
        }

        override suspend fun myChannelTitle(accessToken: String): String? = null
    }

    private class Harness(
        val google: FakeGoogleAuth,
        val data: FakeData,
        val accounts: MutableStateFlow<Map<String, YouTubeAccount>>,
        val saved: MutableMap<String, List<ChannelSeed>>,
        val sync: YouTubeSubscriptionSync,
    )

    private fun harness(accounts: Map<String, YouTubeAccount>): Harness {
        val google = FakeGoogleAuth()
        val data = FakeData()
        val store = MutableStateFlow(accounts)
        val saved = HashMap<String, List<ChannelSeed>>()
        val auth = YouTubeAuth(
            api = google,
            client = MutableStateFlow(GoogleOAuthClient("test-client-id", "test-client-secret")),
            accounts = store,
            updateAccounts = { transform -> store.update(transform) },
            clock = { start },
        )
        val sync = YouTubeSubscriptionSync(
            auth = auth,
            data = data,
            accounts = store,
            save = { profile, seeds -> saved[profile.value] = seeds },
            clock = { start + 1 },
        )
        return Harness(google, data, store, saved, sync)
    }

    private fun signedIn(token: String) = YouTubeAccount(token, "Test Channel", start)

    @Test
    fun syncSavesTheSubscriptionsAndRecordsTheTime() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.data.byToken["access-for-owner-refresh"] = listOf(c1, c2)
        assertEquals(SyncResult.Synced(2), h.sync.sync(owner))
        assertEquals(listOf(c1, c2), h.saved[owner.value])
        assertEquals(start + 1, h.accounts.value.getValue(owner.value).lastSyncAt)
    }

    @Test
    fun eachProfileSyncsWithItsOwnToken() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh"), kid.value to signedIn("kid-refresh")))
        h.data.byToken["access-for-owner-refresh"] = listOf(c1)
        h.data.byToken["access-for-kid-refresh"] = listOf(c2)
        h.sync.sync(kid)
        h.sync.sync(owner)
        assertEquals(listOf("access-for-kid-refresh", "access-for-owner-refresh"), h.data.tokensUsed)
        assertEquals(listOf(c2), h.saved[kid.value])
        assertEquals(listOf(c1), h.saved[owner.value])
    }

    @Test
    fun profileWithoutASignInIsSkipped() = runTest {
        val h = harness(emptyMap())
        assertEquals(SyncResult.NotSignedIn, h.sync.sync(kid))
        assertEquals(emptyList<String>(), h.data.tokensUsed)
    }

    @Test
    fun failureKeepsTheOldList() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.data.failing = true
        assertEquals(SyncResult.Failed, h.sync.sync(owner))
        assertNull(h.saved[owner.value])
        assertNull(h.accounts.value.getValue(owner.value).lastSyncAt)
    }

    @Test
    fun refreshNetworkFailureKeepsTheOldList() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.google.refreshFailsWithIo = true
        assertEquals(SyncResult.Failed, h.sync.sync(owner))
        assertNull(h.saved[owner.value])
    }

    @Test
    fun rejectedAccessTokenIsRefreshedOnceAndRetried() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.data.byToken["access-for-owner-refresh"] = listOf(c1)
        h.data.unauthorizedTimes = 1
        assertEquals(SyncResult.Synced(1), h.sync.sync(owner))
        assertEquals(2, h.google.refreshCalls.size)
    }

    @Test
    fun rejectedTwiceFailsWithoutLooping() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.data.unauthorizedTimes = 5
        assertEquals(SyncResult.Failed, h.sync.sync(owner))
        assertEquals(2, h.data.tokensUsed.size)
        assertNull(h.saved[owner.value])
    }

    @Test
    fun revokedSignInKeepsTheSyncedListAndAsksToSignInAgain() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.google.refreshes["owner-refresh"] = com.garulf.overwatch.youtube.oauth.TokenRefresh.Revoked
        assertEquals(SyncResult.NeedsSignIn, h.sync.sync(owner))
        assertNull(h.saved[owner.value])
    }

    @Test
    fun syncAllCoversOnlySignedInProfilesAndReportsFailures() = runTest {
        val h = harness(
            mapOf(
                owner.value to signedIn("owner-refresh"),
                kid.value to signedIn("kid-refresh"),
                "p00000002" to YouTubeAccount(null, "Gone", start),
            ),
        )
        h.google.refreshes["kid-refresh"] = com.garulf.overwatch.youtube.oauth.TokenRefresh.Revoked
        assertEquals(true, h.sync.syncAll())
        assertEquals(setOf(owner.value), h.saved.keys)
        h.data.failing = true
        assertEquals(false, h.sync.syncAll())
    }

    @Test
    fun signOutDuringASyncKeepsTheListEmpty() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.data.byToken["access-for-owner-refresh"] = listOf(c1, c2)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        h.data.gate = gate
        val running = async { h.sync.sync(owner) }
        testScheduler.runCurrent()
        h.sync.signOut(owner)
        gate.complete(Unit)
        assertEquals(SyncResult.NotSignedIn, running.await())
        assertEquals(emptyList<ChannelSeed>(), h.saved[owner.value])
        assertEquals(emptyMap<String, YouTubeAccount>(), h.accounts.value)
        assertEquals(listOf("owner-refresh"), h.google.revoked)
    }

    @Test
    fun signOutWithoutAnAccountStillClearsTheSyncedList() = runTest {
        val h = harness(emptyMap())
        h.sync.signOut(kid)
        assertEquals(emptyList<ChannelSeed>(), h.saved[kid.value])
        assertEquals(emptyList<String>(), h.google.revoked)
    }

    @Test
    fun rejectedClientIsReportedAndNotRetried() = runTest {
        val h = harness(mapOf(owner.value to signedIn("owner-refresh")))
        h.google.refreshRejectsClient = true
        assertEquals(SyncResult.ClientRejected, h.sync.sync(owner))
        assertEquals(true, h.sync.syncAll())
        assertNull(h.saved[owner.value])
    }
}
