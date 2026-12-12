package com.garulf.overwatch.games

import com.garulf.overwatch.data.HostAppSteamMatch
import com.garulf.overwatch.data.HostAppSteamMatchDao
import com.garulf.overwatch.data.MATCH_SOURCE_MANUAL
import com.garulf.overwatch.data.MATCH_SOURCE_STORE
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.StoreSearchApi
import com.garulf.overwatch.steam.StoreSearchItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class InMemoryMatchDao : HostAppSteamMatchDao {
    val rows = MutableStateFlow<Map<String, HostAppSteamMatch>>(emptyMap())
    override fun observeAll(): Flow<List<HostAppSteamMatch>> = rows.map { it.values.toList() }
    override suspend fun all(): List<HostAppSteamMatch> = rows.value.values.toList()
    override suspend fun upsert(match: HostAppSteamMatch) = rows.update { it + (match.title to match) }
    override suspend fun delete(title: String) = rows.update { it - title }
}

private class FakeSearch(private val answers: Map<String, List<StoreSearchItem>?>) : StoreSearchApi {
    val terms = mutableListOf<String>()
    override suspend fun search(term: String): List<StoreSearchItem>? {
        terms += term
        return answers[term]
    }
}

private val DAY = 24L * 60 * 60 * 1000
private val hades = listOf(StoreSearchItem("app", 1145360, "Hades"), StoreSearchItem("app", 1145350, "Hades II"))

class ArtMatchesTest {
    private val dao = InMemoryMatchDao()
    private var now = 1_000_000L

    private fun matches(search: StoreSearchApi) = RoomArtMatches(dao, search, clock = { now })

    @Test
    fun aStoreHitIsStoredAndExposed() = runTest {
        val search = FakeSearch(mapOf("HADES" to hades))
        val art = matches(search)
        art.resolve(listOf("HADES"))
        assertEquals(mapOf("hades" to 1145360), art.matches.first())
        assertEquals(MATCH_SOURCE_STORE, dao.rows.value.getValue("hades").source)
    }

    @Test
    fun aKnownTitleIsNotSearchedAgain() = runTest {
        val search = FakeSearch(mapOf("Hades" to hades))
        val art = matches(search)
        art.resolve(listOf("Hades"))
        art.resolve(listOf("Hades", "hades"))
        assertEquals(listOf("Hades"), search.terms)
    }

    @Test
    fun noHitIsRememberedAsNone() = runTest {
        val search = FakeSearch(mapOf("Desktop" to emptyList()))
        val art = matches(search)
        art.resolve(listOf("Desktop"))
        assertNull(dao.rows.value.getValue("desktop").steamAppId)
        assertEquals(emptyMap<String, Int>(), art.matches.first())
        art.resolve(listOf("Desktop"))
        assertEquals(1, search.terms.size)
    }

    @Test
    fun aNegativeIsRetriedAfterThirtyDays() = runTest {
        val search = FakeSearch(mapOf("Desktop" to emptyList()))
        val art = matches(search)
        art.resolve(listOf("Desktop"))
        now += 29 * DAY
        art.resolve(listOf("Desktop"))
        assertEquals(1, search.terms.size)
        now += 2 * DAY
        art.resolve(listOf("Desktop"))
        assertEquals(2, search.terms.size)
    }

    @Test
    fun aFailedSearchIsNotRemembered() = runTest {
        val search = FakeSearch(mapOf("Hades" to null))
        val art = matches(search)
        art.resolve(listOf("Hades"))
        assertEquals(emptyMap<String, HostAppSteamMatch>(), dao.rows.value)
    }

    @Test
    fun aFailureStopsTheBatch() = runTest {
        val search = FakeSearch(mapOf("A" to null, "B" to emptyList()))
        matches(search).resolve(listOf("A", "B"))
        assertEquals(listOf("A"), search.terms)
    }

    @Test
    fun aManualIdBeatsTheStoreAndIsNeverSearched() = runTest {
        val search = FakeSearch(mapOf("Hades" to hades))
        val art = matches(search)
        art.setOverride("Hades", 42)
        art.resolve(listOf("Hades"))
        assertEquals(mapOf("hades" to 42), art.matches.first())
        assertEquals(MATCH_SOURCE_MANUAL, dao.rows.value.getValue("hades").source)
        assertEquals(emptyList<String>(), search.terms)
    }

    @Test
    fun clearingAnOverrideFallsBackToSearching() = runTest {
        val search = FakeSearch(mapOf("Hades" to hades))
        val art = matches(search)
        art.setOverride("Hades", 42)
        art.setOverride("Hades", null)
        art.resolve(listOf("Hades"))
        assertEquals(mapOf("hades" to 1145360), art.matches.first())
    }

    @Test
    fun titlesThatNormalizeToNothingAreSkipped() = runTest {
        val search = FakeSearch(emptyMap())
        matches(search).resolve(listOf("™"))
        assertEquals(emptyList<String>(), search.terms)
    }

    @Test
    fun mergeGivesHostOnlyAppsTheirMatchedArt() {
        val entries = mergeGames(emptyList(), listOf(HostApp("1", "HADES", false)), mapOf("hades" to 1145360))
        assertEquals(1145360, entries.single().artAppId)
    }

    @Test
    fun anOwnedGameKeepsItsOwnAppId() {
        val owned = com.garulf.overwatch.steam.SteamGame(1145360, "Hades", 0, 0, null)
        val entries = mergeGames(listOf(owned), listOf(HostApp("1", "Hades", false)), mapOf("hades" to 5))
        assertEquals(1145360, entries.single().artAppId)
    }

    @Test
    fun anUnmatchedHostAppHasNoSteamArt() {
        assertNull(mergeGames(emptyList(), listOf(HostApp("1", "Desktop", false))).single().artAppId)
    }
}
