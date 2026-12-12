package com.garulf.overwatch.games

import android.util.Log
import com.garulf.overwatch.data.HostAppSteamMatch
import com.garulf.overwatch.data.HostAppSteamMatchDao
import com.garulf.overwatch.data.MATCH_SOURCE_MANUAL
import com.garulf.overwatch.data.MATCH_SOURCE_STORE
import com.garulf.overwatch.steam.StoreSearchApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable

const val NEGATIVE_MATCH_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
const val LOOKUPS_PER_PASS = 10
const val LOOKUP_GAP_MS = 500L

/** What the user chose for a host app's Steam art. */
sealed interface ArtPin {
    /** Back to the automatic match. */
    data object Automatic : ArtPin

    /** Never show Steam art for this app, whatever the store says. */
    data object NoArt : ArtPin
    data class App(val appId: Int) : ArtPin
}

/** A manual choice as it is backed up: [steamAppId] null means no Steam art. */
@Serializable
data class SteamArtPin(val title: String, val steamAppId: Int? = null)

interface SteamArtPinStore {
    suspend fun pins(): List<SteamArtPin>
    suspend fun replacePins(pins: List<SteamArtPin>)
}

object NoSteamArtPins : SteamArtPinStore {
    override suspend fun pins(): List<SteamArtPin> = emptyList()
    override suspend fun replacePins(pins: List<SteamArtPin>) = Unit
}

/** Steam app ids for host apps that no owned game matched, by normalized title. A manual choice beats a store hit. */
interface ArtMatches {
    val matches: Flow<Map<String, Int>>

    /** Looks up some of the titles not yet known, one store search each. Network failures are not remembered. */
    suspend fun resolve(titles: Collection<String>)

    suspend fun setOverride(title: String, pin: ArtPin)
}

object NoArtMatches : ArtMatches {
    override val matches: Flow<Map<String, Int>> = flowOf(emptyMap())
    override suspend fun resolve(titles: Collection<String>) = Unit
    override suspend fun setOverride(title: String, pin: ArtPin) = Unit
}

class RoomArtMatches(
    private val dao: HostAppSteamMatchDao,
    private val search: StoreSearchApi,
    private val clock: () -> Long,
    private val gapMs: Long = LOOKUP_GAP_MS,
    private val perPass: Int = LOOKUPS_PER_PASS,
) : ArtMatches, SteamArtPinStore {
    private val passRunning = Mutex()

    override val matches: Flow<Map<String, Int>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row -> row.steamAppId?.let { row.title to it } }.toMap()
    }

    /** One pass at a time, and no lock is held across the network, so a pin is never kept waiting. */
    override suspend fun resolve(titles: Collection<String>) {
        if (!passRunning.tryLock()) return
        try {
            val known = dao.all().associateBy { it.title }
            val now = clock()
            val due = titles.distinct()
                .filterNot(::isGenericTitle)
                .filter { needsLookup(known[normalizeTitle(it)], now) }
                .take(perPass)
            due.forEachIndexed { index, title ->
                if (index > 0) delay(gapMs)
                if (!lookUp(title, now)) return
            }
        } finally {
            passRunning.unlock()
        }
    }

    private fun needsLookup(row: HostAppSteamMatch?, now: Long): Boolean = when {
        row == null -> true
        row.source == MATCH_SOURCE_MANUAL -> false
        row.steamAppId == null -> now - row.matchedAt >= NEGATIVE_MATCH_MAX_AGE_MS
        else -> false
    }

    private suspend fun lookUp(title: String, now: Long): Boolean {
        val key = normalizeTitle(title)
        if (key.isEmpty()) return true
        val items = try {
            search.search(title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("ArtMatches", "Store lookup failed: ${e.javaClass.simpleName}")
            null
        } ?: return false
        if (dao.find(key)?.source == MATCH_SOURCE_MANUAL) return true
        dao.upsert(HostAppSteamMatch(key, pickStoreMatch(title, items), MATCH_SOURCE_STORE, now))
        return true
    }

    override suspend fun setOverride(title: String, pin: ArtPin) {
        val key = normalizeTitle(title)
        if (key.isEmpty()) return
        when (pin) {
            ArtPin.Automatic -> dao.delete(key)
            ArtPin.NoArt -> dao.upsert(HostAppSteamMatch(key, null, MATCH_SOURCE_MANUAL, clock()))
            is ArtPin.App -> dao.upsert(HostAppSteamMatch(key, pin.appId, MATCH_SOURCE_MANUAL, clock()))
        }
    }

    override suspend fun pins(): List<SteamArtPin> =
        dao.all().filter { it.source == MATCH_SOURCE_MANUAL }.map { SteamArtPin(it.title, it.steamAppId) }.sortedBy { it.title }

    override suspend fun replacePins(pins: List<SteamArtPin>) {
        val manual = pins.filter { it.title == normalizeTitle(it.title) && it.title.isNotEmpty() && (it.steamAppId ?: 1) > 0 }
            .distinctBy { it.title }
            .map { HostAppSteamMatch(it.title, it.steamAppId, MATCH_SOURCE_MANUAL, clock()) }
        dao.replaceManual(manual)
    }
}
