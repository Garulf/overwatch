package com.garulf.overwatch.steam

import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamWorkerTest {
    private val owner = ProfileId("owner")
    private val first = ProfileId("p00000001")
    private val second = ProfileId("p00000002")

    private class RecordingSteam(private val results: Map<ProfileId, SteamStatus>) : SteamLibrary {
        val refreshed = mutableListOf<Pair<ProfileId, Long>>()
        override fun status(profile: ProfileId): Flow<SteamStatus> = flowOf(results.getValue(profile))
        override fun games(profile: ProfileId): Flow<List<SteamGame>?> = flowOf(null)
        override fun assets(appId: Int): Flow<SteamAssets?> = flowOf(null)
        override suspend fun assetsNow(appId: Int): SteamAssets? = null
        override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): SteamStatus {
            refreshed += profile to maxAgeMs
            return results.getValue(profile)
        }
    }

    @Test
    fun refreshesEveryProfileWithSteamId() = runTest {
        val steam = RecordingSteam(mapOf(owner to SteamStatus.Ready, first to SteamStatus.Private))
        val retry = refreshSteamProfiles(steam, listOf(owner, first))
        assertEquals(listOf(owner to 0L, first to 0L), steam.refreshed)
        assertFalse(retry)
    }

    @Test
    fun retryWhenAnyProfileUnreachable() = runTest {
        val steam = RecordingSteam(mapOf(owner to SteamStatus.Ready, first to SteamStatus.Unreachable))
        assertTrue(refreshSteamProfiles(steam, listOf(owner, first)))
    }

    @Test
    fun stopsAfterFirstUnreachable() = runTest {
        val steam = RecordingSteam(
            mapOf(owner to SteamStatus.Unreachable, first to SteamStatus.Ready, second to SteamStatus.Ready),
        )
        val retry = refreshSteamProfiles(steam, listOf(owner, first, second))
        assertEquals(listOf(owner to 0L), steam.refreshed)
        assertTrue(retry)
    }
}
