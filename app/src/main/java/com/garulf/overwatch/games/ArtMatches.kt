package com.garulf.overwatch.games

import android.util.Log
import com.garulf.overwatch.data.HostAppSteamMatch
import com.garulf.overwatch.data.HostAppSteamMatchDao
import com.garulf.overwatch.data.MATCH_SOURCE_MANUAL
import com.garulf.overwatch.data.MATCH_SOURCE_STORE
import com.garulf.overwatch.steam.StoreSearchApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val NEGATIVE_MATCH_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

/** Steam app ids for host apps that no owned game matched, by normalized title. A manual id beats a store hit. */
interface ArtMatches {
    val matches: Flow<Map<String, Int>>

    /** Looks up the titles not yet known, one store search each. Network failures are not remembered. */
    suspend fun resolve(titles: Collection<String>)

    /** Pins [steamAppId] for [title], or clears the pin when null. */
    suspend fun setOverride(title: String, steamAppId: Int?)
}

object NoArtMatches : ArtMatches {
    override val matches: Flow<Map<String, Int>> = flowOf(emptyMap())
    override suspend fun resolve(titles: Collection<String>) = Unit
    override suspend fun setOverride(title: String, steamAppId: Int?) = Unit
}

class RoomArtMatches(
    private val dao: HostAppSteamMatchDao,
    private val search: StoreSearchApi,
    private val clock: () -> Long,
) : ArtMatches {
    private val lock = Mutex()

    override val matches: Flow<Map<String, Int>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row -> row.steamAppId?.let { row.title to it } }.toMap()
    }

    override suspend fun resolve(titles: Collection<String>) = lock.withLock {
        val known = dao.all().associateBy { it.title }
        val now = clock()
        for (title in titles.distinct().filter { needsLookup(known[normalizeTitle(it)], now) }) {
            if (!lookUp(title, now)) break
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
        dao.upsert(HostAppSteamMatch(key, pickStoreMatch(title, items), MATCH_SOURCE_STORE, now))
        return true
    }

    override suspend fun setOverride(title: String, steamAppId: Int?) {
        val key = normalizeTitle(title)
        if (key.isEmpty()) return
        lock.withLock {
            if (steamAppId == null) dao.delete(key)
            else dao.upsert(HostAppSteamMatch(key, steamAppId, MATCH_SOURCE_MANUAL, clock()))
        }
    }
}
