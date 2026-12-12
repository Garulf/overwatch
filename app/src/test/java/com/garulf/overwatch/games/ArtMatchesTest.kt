package com.garulf.overwatch.games

import com.garulf.overwatch.data.HostAppSteamMatch
import com.garulf.overwatch.data.HostAppSteamMatchDao
import com.garulf.overwatch.data.MATCH_SOURCE_MANUAL
import com.garulf.overwatch.data.MATCH_SOURCE_STORE
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.StoreSearchApi
import com.garulf.overwatch.steam.StoreSearchItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class InMemoryMatchDao : HostAppSteamMatchDao {
    val rows = MutableStateFlow<Map<String, HostAppSteamMatch>>(emptyMap())
    override fun observeAll(): Flow<List<HostAppSteamMatch>> = rows.map { it.values.toList() }
    override suspend fun all(): List<HostAppSteamMatch> = rows.value.values.toList()
    override suspend fun find(title: String): HostAppSteamMatch? = rows.value[title]
    override suspend fun deleteManual() = rows.update { r -> r.filterValues { it.source != MATCH_SOURCE_MANUAL } }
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

    private fun matches(search: StoreSearchApi) = RoomArtMatches(dao, search, clock = { now }, gapMs = 0)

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
        val search = FakeSearch(mapOf("Zork" to emptyList()))
        val art = matches(search)
        art.resolve(listOf("Zork"))
        assertNull(dao.rows.value.getValue("zork").steamAppId)
        assertEquals(emptyMap<String, Int>(), art.matches.first())
        art.resolve(listOf("Zork"))
        assertEquals(1, search.terms.size)
    }

    @Test
    fun aNegativeIsRetriedAfterThirtyDays() = runTest {
        val search = FakeSearch(mapOf("Zork" to emptyList()))
        val art = matches(search)
        art.resolve(listOf("Zork"))
        now += 29 * DAY
        art.resolve(listOf("Zork"))
        assertEquals(1, search.terms.size)
        now += 2 * DAY
        art.resolve(listOf("Zork"))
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
        art.setOverride("Hades", ArtPin.App(42))
        art.resolve(listOf("Hades"))
        assertEquals(mapOf("hades" to 42), art.matches.first())
        assertEquals(MATCH_SOURCE_MANUAL, dao.rows.value.getValue("hades").source)
        assertEquals(emptyList<String>(), search.terms)
    }

    @Test
    fun noArtSurvivesReMatching() = runTest {
        val search = FakeSearch(mapOf("Hades" to hades))
        val art = matches(search)
        art.setOverride("Hades", ArtPin.NoArt)
        art.resolve(listOf("Hades"))
        now += 60 * DAY
        art.resolve(listOf("Hades"))
        assertEquals(emptyMap<String, Int>(), art.matches.first())
        assertEquals(emptyList<String>(), search.terms)
        assertEquals(MATCH_SOURCE_MANUAL, dao.rows.value.getValue("hades").source)
    }

    @Test
    fun automaticClearsThePinAndSearchesAgain() = runTest {
        val search = FakeSearch(mapOf("Hades" to hades))
        val art = matches(search)
        art.setOverride("Hades", ArtPin.NoArt)
        art.setOverride("Hades", ArtPin.Automatic)
        art.resolve(listOf("Hades"))
        assertEquals(mapOf("hades" to 1145360), art.matches.first())
    }

    @Test
    fun aPinIsWrittenAtOnceWhileALookupIsWaitingOnTheNetwork() = runTest {
        val gate = CompletableDeferred<List<StoreSearchItem>?>()
        val slow = object : StoreSearchApi {
            override suspend fun search(term: String) = gate.await()
        }
        val art = matches(slow)
        val pass = launch { art.resolve(listOf("Hades")) }
        runCurrent()
        art.setOverride("Doom", ArtPin.App(2280))
        assertEquals(mapOf("doom" to 2280), art.matches.first())
        gate.complete(hades)
        pass.join()
    }

    @Test
    fun aPinSetDuringASearchIsNotOverwrittenByItsResult() = runTest {
        val gate = CompletableDeferred<List<StoreSearchItem>?>()
        val slow = object : StoreSearchApi {
            override suspend fun search(term: String) = gate.await()
        }
        val art = matches(slow)
        val pass = launch { art.resolve(listOf("Hades")) }
        runCurrent()
        art.setOverride("Hades", ArtPin.NoArt)
        gate.complete(hades)
        pass.join()
        assertEquals(MATCH_SOURCE_MANUAL, dao.rows.value.getValue("hades").source)
        assertNull(dao.rows.value.getValue("hades").steamAppId)
    }

    @Test
    fun aPassLooksUpAtMostTenTitlesAndTheRestWaitForTheNextPass() = runTest {
        val titles = (1..25).map { "Game $it" }
        val search = FakeSearch(titles.associateWith { emptyList() })
        val art = matches(search)
        art.resolve(titles)
        assertEquals(10, search.terms.size)
        art.resolve(titles)
        assertEquals(20, search.terms.size)
    }

    @Test
    fun requestsAreSpacedOut() = runTest {
        val search = FakeSearch(mapOf("A" to emptyList(), "B" to emptyList(), "C" to emptyList()))
        val art = RoomArtMatches(dao, search, clock = { now }, gapMs = 500)
        art.resolve(listOf("A", "B", "C"))
        assertEquals(1000L, testScheduler.currentTime)
    }

    @Test
    fun genericHostAppsAreNeverSearched() = runTest {
        val search = FakeSearch(emptyMap())
        matches(search).resolve(listOf("Desktop", "Steam Big Picture"))
        assertEquals(emptyList<String>(), search.terms)
    }

    @Test
    fun manualPinsAreExportedAndRestoredButStoreHitsAreNot() = runTest {
        val art = matches(FakeSearch(mapOf("Hades" to hades)))
        art.resolve(listOf("Hades"))
        art.setOverride("Doom", ArtPin.App(2280))
        art.setOverride("Quake", ArtPin.NoArt)
        assertEquals(listOf(SteamArtPin("doom", 2280), SteamArtPin("quake", null)), art.pins())
        art.replacePins(listOf(SteamArtPin("portal", 400), SteamArtPin("Bad Title", 1), SteamArtPin("neg", -3)))
        assertEquals(listOf(SteamArtPin("portal", 400)), art.pins())
        assertEquals(mapOf("hades" to 1145360, "portal" to 400), art.matches.first())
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
        assertNull(mergeGames(emptyList(), listOf(HostApp("1", "Zork", false))).single().artAppId)
    }
}
