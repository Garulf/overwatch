package com.garulf.overwatch.steam

import com.garulf.overwatch.data.SteamAssetsEntity
import com.garulf.overwatch.data.SteamGameEntity
import com.garulf.overwatch.data.SteamTagEntity
import com.garulf.overwatch.data.toEntity
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SteamRepositoryTest {
    private val key = SteamApiKey("00000000000000000000000000000000")
    private val otherKey = SteamApiKey("11111111111111111111111111111111")
    private val steamId = "76561198000000001"
    private val otherId = "76561198000000002"
    private val now = 100L * DAY_MS
    private val profile = OWNER_PROFILE

    private fun game(appId: Int, recent: Int = 0) =
        SteamGame(appId, "Game $appId", playtimeForeverMin = 60, playtime2WeeksMin = recent, lastPlayedAt = null)

    private fun entity(appId: Int, steamProfile: String = profile.value) =
        SteamGameEntity(steamProfile, appId, "Game $appId", 60, 0, null)

    private open class FakeApi : SteamWebApi {
        var owned = OwnedGames(emptyList(), visible = true)
        var recent = emptyList<SteamGame>()
        var failure: IOException? = null
        val privateIds = HashSet<String>()
        var assetsFailure: IOException? = null
        var ownedCalls = 0
        var recentCalls = 0
        val assetCalls = mutableListOf<List<Int>>()
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        var presenceResult = listOf<SteamPresence>()
        var presenceFailure: Exception? = null
        val presenceQueries = mutableListOf<List<String>>()

        override suspend fun summaries(key: SteamApiKey, steamIds: List<String>): List<SteamPresence> {
            presenceQueries += steamIds
            presenceFailure?.let { throw it }
            return presenceResult
        }

        override suspend fun ownedGames(key: SteamApiKey, steamId: String): OwnedGames {
            ownedCalls++
            gate?.await()
            failure?.let { throw it }
            if (steamId in privateIds) return OwnedGames(emptyList(), visible = false)
            return owned
        }

        override suspend fun recentlyPlayed(key: SteamApiKey, steamId: String): List<SteamGame> {
            recentCalls++
            failure?.let { throw it }
            return recent
        }

        override suspend fun assets(appIds: List<Int>): List<SteamAssets> {
            assetCalls += appIds
            assetsFailure?.let { throw it }
            return appIds.map { SteamAssets(it, "c$it", "h$it", "r$it", "l$it") }
        }

        var tagLists = mutableListOf<String?>()
        var tagAnswer = SteamTagList("hash-1", mapOf(113 to "Free to Play"))

        override suspend fun tagList(haveVersionHash: String?): SteamTagList {
            tagLists += haveVersionHash
            return tagAnswer
        }
    }

    private class Harness(
        val api: FakeApi,
        val dao: InMemorySteamDao,
        val key: MutableStateFlow<SteamApiKey?>,
        val ids: MutableStateFlow<Map<String, String>>,
        val repository: SteamRepository,
    )

    private fun TestScope.harness(
        key: SteamApiKey? = this@SteamRepositoryTest.key,
        ids: Map<String, String> = mapOf(profile.value to steamId),
        dao: InMemorySteamDao = InMemorySteamDao(),
        api: FakeApi = FakeApi(),
    ): Harness {
        val keyFlow = MutableStateFlow(key)
        val idFlow = MutableStateFlow(ids)
        val repository = SteamRepository(
            key = keyFlow,
            steamIds = idFlow,
            api = api,
            dao = dao,
            clock = { now },
            scope = backgroundScope,
            io = StandardTestDispatcher(testScheduler),
        )
        runCurrent()
        return Harness(api, dao, keyFlow, idFlow, repository)
    }

    private val second = ProfileId("p00000001")

    @Test
    fun presenceFailureKeepsKey() = runTest {
        val api = FakeApi().apply { presenceFailure = SteamApiException.Unauthorized() }
        val h = harness(api = api)
        assertNull(h.repository.presence(listOf(steamId)))
        assertEquals(1, api.presenceQueries.size)
        assertNotEquals(SteamStatus.KeyRejected, h.repository.status(profile).first())
        api.presenceFailure = null
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun presenceIsKeyedBySteamId() = runTest {
        val api = FakeApi().apply { presenceResult = listOf(SteamPresence(steamId, "Game", 440), SteamPresence(otherId, null, null)) }
        val h = harness(api = api)
        assertEquals(
            mapOf(steamId to SteamPresence(steamId, "Game", 440), otherId to SteamPresence(otherId, null, null)),
            h.repository.presence(listOf(steamId, otherId)),
        )
    }

    @Test
    fun presenceWithoutKeyIsNullAndAsksNothing() = runTest {
        val api = FakeApi()
        val h = harness(key = null, api = api)
        assertNull(h.repository.presence(listOf(steamId)))
        assertEquals(0, api.presenceQueries.size)
    }

    @Test
    fun presenceTransportFailureIsNull() = runTest {
        val api = FakeApi().apply { presenceFailure = IOException("down") }
        assertNull(harness(api = api).repository.presence(listOf(steamId)))
    }

    @Test
    fun statusIsPerProfile() = runTest {
        val api = FakeApi().apply { privateIds += otherId }
        val h = harness(ids = mapOf(profile.value to steamId, second.value to otherId), api = api)
        h.repository.refresh(profile)
        h.repository.refresh(second)
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
        assertEquals(SteamStatus.Private, h.repository.status(second).first())
    }

    @Test
    fun keyRejectionReachesEveryProfile() = runTest {
        val api = FakeApi().apply { failure = SteamApiException.Unauthorized() }
        val h = harness(ids = mapOf(profile.value to steamId, second.value to otherId), api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.KeyRejected, h.repository.status(profile).first())
        assertEquals(SteamStatus.KeyRejected, h.repository.status(second).first())
    }

    @Test
    fun profileWithoutSteamIdIsNotSetUp() = runTest {
        val h = harness()
        assertEquals(SteamStatus.Loading, h.repository.status(profile).first())
        assertEquals(SteamStatus.NotSetUp, h.repository.status(second).first())
        assertEquals(SteamStatus.NotSetUp, h.repository.refresh(second))
    }

    @Test
    fun refreshReturnsItsStatus() = runTest {
        val api = FakeApi()
        val h = harness(api = api)
        assertEquals(SteamStatus.Ready, h.repository.refresh(profile))
        api.failure = IOException("offline")
        assertEquals(SteamStatus.Unreachable, h.repository.refresh(profile, 0))
    }

    @Test
    fun constructionAndObservingDoNotFetch() = runTest {
        val h = harness()
        backgroundScope.launch { h.repository.games(profile).collect {} }
        backgroundScope.launch { h.repository.assets(440).collect {} }
        runCurrent()
        assertEquals(0, h.api.ownedCalls + h.api.recentCalls + h.api.assetCalls.size)
    }

    @Test
    fun neverSyncedGamesAreNull() = runTest {
        val h = harness()
        assertNull(h.repository.games(profile).first())
    }

    @Test
    fun notSetUpWithoutKeyOrId() = runTest {
        val noKey = harness(key = null)
        noKey.repository.refresh(profile)
        assertEquals(SteamStatus.NotSetUp, noKey.repository.status(profile).first())
        val noId = harness(ids = emptyMap())
        noId.repository.refresh(profile)
        assertEquals(SteamStatus.NotSetUp, noId.repository.status(profile).first())
        assertEquals(0, noKey.api.ownedCalls + noId.api.ownedCalls)
    }

    @Test
    fun refreshStoresMergedGames() = runTest {
        val api = FakeApi().apply {
            owned = OwnedGames(listOf(game(1), game(2)), visible = true)
            recent = listOf(game(2, recent = 90), game(3, recent = 30))
        }
        val h = harness(api = api)
        h.repository.refresh(profile)
        val games = checkNotNull(h.repository.games(profile).first())
        assertEquals(listOf(1, 2, 3), games.map { it.appId })
        assertEquals(90, games.single { it.appId == 2 }.playtime2WeeksMin)
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun freshSkipsFetch() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now - 60_000) }
        val h = harness(dao = dao)
        h.repository.refresh(profile)
        assertEquals(0, h.api.ownedCalls)
    }

    @Test
    fun staleRefetches() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now - STEAM_MAX_AGE_MS - 1) }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(7)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        assertEquals(1, api.ownedCalls)
        assertEquals(listOf(7), dao.gamesOf(profile.value).map { it.appId })
    }

    @Test
    fun zeroMaxAgeAlwaysRefetches() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now) }
        val h = harness(dao = dao)
        h.repository.refresh(profile, 0)
        assertEquals(1, h.api.ownedCalls)
    }

    @Test
    fun keyRejectedKeepsCacheAndStopsRetrying() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), 0) }
        val api = FakeApi().apply { failure = SteamApiException.Unauthorized() }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.KeyRejected, h.repository.status(profile).first())
        assertEquals(1, dao.gamesOf(profile.value).size)
        h.repository.refresh(profile)
        assertEquals(1, api.ownedCalls)
        h.key.value = otherKey
        runCurrent()
        h.repository.refresh(profile)
        assertEquals(2, api.ownedCalls)
    }

    @Test
    fun reenteringTheSameKeyAfterRemovalRetries() = runTest {
        val api = FakeApi().apply { failure = SteamApiException.Unauthorized() }
        val h = harness(api = api)
        h.repository.refresh(profile)
        h.key.value = null
        runCurrent()
        h.key.value = key
        runCurrent()
        h.repository.refresh(profile)
        assertEquals(2, api.ownedCalls)
    }

    @Test
    fun privateProfileKeepsCache() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), 0) }
        val api = FakeApi().apply { owned = OwnedGames(emptyList(), visible = false) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Private, h.repository.status(profile).first())
        assertEquals(listOf(1), dao.gamesOf(profile.value).map { it.appId })
    }

    @Test
    fun unreachableKeepsCache() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), 0) }
        val api = FakeApi().apply { failure = IOException("offline") }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Unreachable, h.repository.status(profile).first())
        assertEquals(listOf(1), dao.gamesOf(profile.value).map { it.appId })
    }

    @Test
    fun steamIdChangeClearsProfile() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now) }
        val h = harness(dao = dao)
        assertEquals(0, dao.clearCount)
        h.ids.value = mapOf(profile.value to otherId)
        runCurrent()
        assertEquals(1, dao.clearCount)
        assertEquals(emptyList<SteamGameEntity>(), dao.gamesOf(profile.value))
    }

    @Test
    fun steamIdChangedWhileStoppedClears() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, otherId, listOf(entity(1)), now) }
        harness(dao = dao)
        assertEquals(1, dao.clearCount)
        assertEquals(emptyList<SteamGameEntity>(), dao.gamesOf(profile.value))
    }

    @Test
    fun sameSteamIdAfterRestartKeepsCache() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now) }
        harness(dao = dao)
        assertEquals(0, dao.clearCount)
        assertEquals(1, dao.gamesOf(profile.value).size)
    }

    @Test
    fun differentIdNeverCountsAsFresh() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, otherId, listOf(entity(1)), now) }
        val h = harness(dao = dao)
        h.repository.refresh(profile)
        assertEquals(1, h.api.ownedCalls)
    }

    @Test
    fun concurrentRefreshesFetchOnce() = runTest {
        val api = FakeApi().apply {
            owned = OwnedGames(listOf(game(1)), visible = true)
            gate = kotlinx.coroutines.CompletableDeferred()
        }
        val h = harness(api = api)
        val first = backgroundScope.launch { h.repository.refresh(profile) }
        val second = backgroundScope.launch { h.repository.refresh(profile) }
        runCurrent()
        api.gate!!.complete(Unit)
        runCurrent()
        first.join()
        second.join()
        assertEquals(1, api.ownedCalls)
    }

    @Test
    fun assetsFetchedInBatchesOfFifty() = runTest {
        val api = FakeApi().apply { owned = OwnedGames((1..120).map { game(it) }, visible = true) }
        val h = harness(api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(listOf(50, 50, 20), api.assetCalls.map { it.size })
        assertNotNull(h.dao.assets(1))
    }

    @Test
    fun freshAssetsSkipped() = runTest {
        val dao = InMemorySteamDao().apply {
            seedAssets(SteamAssetsEntity(1, "c", "h", "r", "l", fetchedAt = now - 29 * DAY_MS))
            seedAssets(SteamAssetsEntity(2, "c", "h", "r", "l", fetchedAt = now - 31 * DAY_MS))
            seedStoreInfo(SteamStoreInfo(1).toEntity(now - 29 * DAY_MS))
        }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(1), game(2), game(3)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(listOf(listOf(2, 3)), api.assetCalls)
    }

    @Test
    fun assetFailuresAreIgnored() = runTest {
        val api = FakeApi().apply {
            owned = OwnedGames(listOf(game(1)), visible = true)
            assetsFailure = IOException("cdn down")
        }
        val h = harness(api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun databaseFailureDuringRefreshIsUnreachable() = runTest {
        val dao = InMemorySteamDao().apply { failure = android.database.sqlite.SQLiteException("disk full") }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(1)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun databaseFailureInAssetJobDoesNotEscape() = runTest {
        val dao = InMemorySteamDao().apply { assetFailure = IllegalStateException("db closed") }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(1)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun databaseFailureInIdCheckDoesNotEscape() = runTest {
        val dao = InMemorySteamDao().apply { storedIdFailure = IllegalStateException("db closed") }
        harness(dao = dao)
        runCurrent()
    }

    @Test
    fun rejectedKeyStaysRejectedWhenSetupIsRestored() = runTest {
        val api = FakeApi().apply { failure = SteamApiException.Unauthorized() }
        val h = harness(api = api)
        h.repository.refresh(profile)
        h.ids.value = emptyMap()
        runCurrent()
        assertEquals(SteamStatus.NotSetUp, h.repository.status(profile).first())
        h.ids.value = mapOf(profile.value to steamId)
        runCurrent()
        h.repository.refresh(profile)
        assertEquals(SteamStatus.KeyRejected, h.repository.status(profile).first())
        assertEquals(1, api.ownedCalls)
    }

    @Test
    fun setupChangesDoNotClobberErrorStatus() = runTest {
        val api = FakeApi().apply { failure = IOException("offline") }
        val h = harness(api = api)
        h.repository.refresh(profile)
        h.ids.value = mapOf(profile.value to steamId, "guest" to otherId)
        runCurrent()
        assertEquals(SteamStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun freshCacheSkipClearsStaleErrorStatus() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), now - 60_000) }
        val api = FakeApi().apply { failure = IOException("offline") }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile, 0)
        assertEquals(SteamStatus.Unreachable, h.repository.status(profile).first())
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun recentFailureAfterOwnedKeepsCache() = runTest {
        val dao = InMemorySteamDao().apply { seedGames(profile.value, steamId, listOf(entity(1)), 0) }
        val api = object : SteamWebApi by FakeApi() {
            override suspend fun ownedGames(key: SteamApiKey, steamId: String) = OwnedGames(listOf(game(9)), visible = true)
            override suspend fun recentlyPlayed(key: SteamApiKey, steamId: String): List<SteamGame> = throw IOException("cut")
        }
        val repository = SteamRepository(
            MutableStateFlow(key), MutableStateFlow(mapOf(profile.value to steamId)), api, dao, { now }, backgroundScope,
            StandardTestDispatcher(testScheduler),
        )
        runCurrent()
        repository.refresh(profile)
        assertEquals(SteamStatus.Unreachable, repository.status(profile).first())
        assertEquals(listOf(1), dao.gamesOf(profile.value).map { it.appId })
    }

    @Test
    fun rateLimitedIsUnreachable() = runTest {
        val api = FakeApi().apply { failure = SteamApiException.RateLimited() }
        val h = harness(api = api)
        h.repository.refresh(profile)
        assertEquals(SteamStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun emptyAssetRowsRetryAfterADay() = runTest {
        val empty = { id: Int, age: Long -> SteamAssetsEntity(id, null, null, null, null, now - age) }
        val dao = InMemorySteamDao().apply {
            seedAssets(empty(1, 2 * DAY_MS))
            seedAssets(empty(2, DAY_MS / 2))
            listOf(1, 2).forEach { seedStoreInfo(SteamStoreInfo(it).toEntity(now - DAY_MS / 2)) }
        }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(1), game(2)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(listOf(listOf(1)), api.assetCalls)
    }

    @Test
    fun assetsNowUsesCacheThenApi() = runTest {
        val dao = InMemorySteamDao().apply { seedAssets(SteamAssetsEntity(440, "c", "h", "r", "l", now)) }
        val h = harness(dao = dao)
        assertEquals("c", h.repository.assetsNow(440)?.capsule)
        assertEquals(0, h.api.assetCalls.size)
        assertEquals("c620", h.repository.assetsNow(620)?.capsule)
        assertEquals(listOf(listOf(620)), h.api.assetCalls)
        h.repository.assetsNow(620)
        assertEquals(1, h.api.assetCalls.size)
    }
    @Test
    fun assetRowsWithoutStoreDataAreFetchedOnce() = runTest {
        val dao = InMemorySteamDao().apply { seedAssets(SteamAssetsEntity(1, "c", "h", "r", "l", fetchedAt = now - DAY_MS)) }
        val api = FakeApi().apply { owned = OwnedGames(listOf(game(1)), visible = true) }
        val h = harness(dao = dao, api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(listOf(listOf(1)), api.assetCalls)
        assertEquals(SteamStoreInfo(1), h.repository.storeInfos(listOf(1))[1])
        h.repository.refresh(profile, 0)
        runCurrent()
        assertEquals(1, api.assetCalls.size)
    }

    @Test
    fun gamesTheStoreDoesNotReturnGetEmptyStoreData() = runTest {
        val api = object : FakeApi() {
            override suspend fun storeItems(appIds: List<Int>): List<SteamStoreItem> = emptyList()
        }.apply { owned = OwnedGames(listOf(game(7)), visible = true) }
        val h = harness(api = api)
        h.repository.refresh(profile)
        runCurrent()
        assertEquals(SteamStoreInfo(7), h.repository.storeInfo(7).first())
    }

    @Test
    fun refreshStoreInfoFetchesAMissingGameAndTheTagNames() = runTest {
        val api = FakeApi()
        val h = harness(api = api)
        h.repository.refreshStoreInfo(440)
        assertEquals(listOf(listOf(440)), api.assetCalls)
        assertEquals(listOf<String?>(null), api.tagLists)
        assertEquals(mapOf(113 to "Free to Play"), h.repository.tagNames().first())
        h.repository.refreshStoreInfo(440)
        assertEquals(1, api.assetCalls.size)
        assertEquals(1, api.tagLists.size)
    }

    @Test
    fun aMonthOldTagListIsAskedForWithItsVersion() = runTest {
        val dao = InMemorySteamDao().apply {
            seedTags(listOf(SteamTagEntity(113, "Free to Play")), "hash-1", now - 31 * DAY_MS)
            seedStoreInfo(SteamStoreInfo(440).toEntity(now))
        }
        val api = FakeApi().apply { tagAnswer = SteamTagList("hash-1", emptyMap()) }
        val h = harness(dao = dao, api = api)
        h.repository.refreshStoreInfo(440)
        assertEquals(listOf<String?>("hash-1"), api.tagLists)
        assertEquals(mapOf(113 to "Free to Play"), h.repository.tagNames().first())
        assertTrue(api.assetCalls.isEmpty())
    }
}

private const val DAY_MS = 86_400_000L
