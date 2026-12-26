package com.garulf.overwatch.plex

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.util.Log
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.plex.player.followingEpisode
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.PlexSecrets
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException

sealed interface PlexStatus {
    data object Loading : PlexStatus
    data object SignedOut : PlexStatus
    data object Ready : PlexStatus
    data object Unreachable : PlexStatus
    data object NeedsSignIn : PlexStatus
    data object NotLinked : PlexStatus
}

sealed interface ItemRefresh {
    data class Ok(val detail: PlexDetail) : ItemRefresh
    data object NotFound : ItemRefresh
    data object Failed : ItemRefresh
}

const val CONTINUE_MAX_AGE_MS = 60_000L
const val LIBRARY_MAX_AGE_MS = 6 * 3_600_000L
const val CHILDREN_MAX_AGE_MS = 15 * 60_000L
const val RECENT_MAX_AGE_MS = 15 * 60_000L
const val RELATED_MAX_AGE_MS = 6 * 3_600_000L
const val RELATED_TIMEOUT_MS = 4_000L
private const val RICH_MEMO_SIZE = 40

/** A handoff to Plex forces a refetch; otherwise the cache is reused for [RECENT_MAX_AGE_MS]. */
suspend fun PlexLibrary.refreshRecentForHome(profile: ProfileId, force: Boolean) =
    refreshRecent(profile, if (force) 0 else RECENT_MAX_AGE_MS)

interface PlexLibrary {
    val status: StateFlow<PlexStatus>
    fun status(profile: ProfileId): Flow<PlexStatus>
    val serverUri: StateFlow<String?>
    fun continueWatching(profile: ProfileId): Flow<List<PlexItem>>
    fun recent(profile: ProfileId): Flow<List<PlexItem>>
    fun unwatched(profile: ProfileId): Flow<List<PlexItem>>
    fun library(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?>
    fun recentlyPlayed(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> = flowOf(emptyList())
    fun children(ratingKey: String, profile: ProfileId): Flow<List<PlexItem>?>
    fun item(ratingKey: String, profile: ProfileId): Flow<PlexItem?>
    suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long = CONTINUE_MAX_AGE_MS)
    suspend fun refreshRecent(profile: ProfileId, maxAgeMs: Long = RECENT_MAX_AGE_MS)
    suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long = LIBRARY_MAX_AGE_MS)
    suspend fun refreshRecentlyPlayed(kind: PlexKind, profile: ProfileId) {}
    suspend fun refreshChildren(ratingKey: String, profile: ProfileId, maxAgeMs: Long = CHILDREN_MAX_AGE_MS)
    suspend fun refreshItem(ratingKey: String, profile: ProfileId, includeOnDeck: Boolean = false): ItemRefresh
    suspend fun setWatched(item: PlexItem, watched: Boolean, profile: ProfileId): Boolean
    suspend fun selectStreams(partId: Long, audio: Long?, subtitle: Long?, profile: ProfileId): Boolean

    /** The rich details from the last details call for this item, kept in memory. */
    fun cachedRich(ratingKey: String, profile: ProfileId): PlexRichDetail? = null

    /** Plex's related rows for a movie or show; empty when the server is slow, unreachable or has none. */
    suspend fun related(ratingKey: String, profile: ProfileId): List<RelatedRow> = emptyList()

    /** The library items in [collection], from its section. */
    suspend fun collection(sectionKey: String, collection: PlexTag, kind: PlexKind, profile: ProfileId): List<PlexItem> = emptyList()
}

private class Fetched<T>(val value: T)
private class ProfileFetch<T>(val cacheId: String, val value: T)

internal data class PlexViewer(val profile: ProfileId, val server: String, val user: String?, val admin: Boolean)

private fun PlexAccount.viewer(profile: ProfileId): PlexViewer? {
    if (!isLinked(profile) || (tokenFor(profile) == null && userTokenFor(profile) == null)) return null
    val link = links[profile.value]
    return PlexViewer(profile, server.machineId, link?.uuid, link?.admin != false)
}

// A separate Android user's local "owner" cache may contain the Plex admin's history from older versions.
private fun PlexAccount.cacheIdFor(profile: ProfileId, link: PlexUserLink? = links[profile.value]): String =
    if (managedSecondary && profile.isOwner && link != null) "${profile.value}:plex:${link.uuid}" else profile.value

private const val TAG = "PlexRepository"
private val LIBRARY_KINDS = listOf(PlexKind.MOVIE, PlexKind.SHOW)

@OptIn(ExperimentalCoroutinesApi::class)
class PlexRepository(
    private val account: Flow<PlexAccount?>,
    private val serverFor: (baseUri: String, token: String) -> PlexServerApi,
    private val tv: PlexTvApi,
    private val prober: ConnectionProber,
    private val cache: PlexCache,
    private val saveServer: suspend (PlexServerConfig) -> Unit,
    private val saveProfileServerToken: suspend (ProfileId, userToken: String, serverToken: String) -> Unit,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val loadMachineId: suspend () -> String? = { null },
    private val saveMachineId: suspend (String) -> Unit = {},
    private val onServerChanged: suspend () -> Unit = {},
) : PlexLibrary {
    private val mutableStatus = MutableStateFlow<PlexStatus>(PlexStatus.Loading)
    override val status: StateFlow<PlexStatus> = mutableStatus

    private val flagged = MutableStateFlow<Set<String>>(emptySet())
    private val cacheAccount = MutableStateFlow<PlexAccount?>(null)
    private val derivedTokens = HashMap<String, Pair<String, String>>()
    private var linkSnapshot: Pair<Map<String, PlexUserLink>, Map<String, PlexProfileTokens>>? = null
    private var knownLinks: Map<String, PlexUserLink>? = null

    override fun status(profile: ProfileId): Flow<PlexStatus> =
        combine(account, mutableStatus, flagged) { current, global, flags ->
            when {
                current == null || global == PlexStatus.SignedOut -> global
                !current.isLinked(profile) || profile.value in flags -> PlexStatus.NotLinked
                else -> global
            }
        }.distinctUntilChanged()

    private val mutableServerUri = MutableStateFlow<String?>(null)
    override val serverUri: StateFlow<String?> = mutableServerUri

    @Volatile
    private var tokenSnapshot: String? = null

    fun artTarget(): Pair<HttpUrl, String>? {
        val token = tokenSnapshot ?: return null
        val uri = mutableServerUri.value?.toHttpUrlOrNull() ?: return null
        return uri to token
    }

    private val locks = HashMap<String, Mutex>()
    private val richMemo = PlexMemo<PlexRichDetail>(RICH_MEMO_SIZE, Long.MAX_VALUE, clock)
    private val relatedMemo = PlexMemo<List<RelatedRow>>(RICH_MEMO_SIZE, RELATED_MAX_AGE_MS, clock)
    private val collectionMemo = PlexMemo<List<PlexItem>>(RICH_MEMO_SIZE, RELATED_MAX_AGE_MS, clock)
    private var rejected: PlexSecrets? = null
    private var knownMachineId: String? = null
    private val reconnectLock = Mutex()
    private var reconnectAllowedAt = 0L

    init {
        scope.launch {
            account.collect { current ->
                onAccount(current)
                cacheAccount.value = current
            }
        }
    }

    private suspend fun onAccount(current: PlexAccount?) {
        tokenSnapshot = current?.secrets?.serverToken
        clearFlagsWhenTokensChange(current)
        clearProfilesWhoseLinkChanged(current)
        if (current == null) {
            rejected = null
            mutableServerUri.value = null
            mutableStatus.value = PlexStatus.SignedOut
            return
        }
        val known = knownMachineId ?: loadMachineId()
        val machineChanged = known != null && known != current.server.machineId
        if (machineChanged) {
            clearMemos()
            cache.clearAll()
            onServerChanged()
        }
        if (machineChanged || mutableServerUri.value == null) mutableServerUri.value = current.server.preferredUri
        if (known != current.server.machineId) saveMachineId(current.server.machineId)
        knownMachineId = current.server.machineId
        if (rejected != current.secrets) {
            rejected = null
            if (mutableStatus.value.let { it is PlexStatus.SignedOut || it is PlexStatus.NeedsSignIn || it is PlexStatus.Loading }) {
                mutableStatus.value = PlexStatus.Ready
            }
        }
    }

    private fun clearFlagsWhenTokensChange(current: PlexAccount?) {
        val snapshot = current?.let { it.links to it.profileTokens }
        if (snapshot == linkSnapshot) return
        linkSnapshot = snapshot
        synchronized(derivedTokens) { derivedTokens.clear() }
        flagged.value = emptySet()
    }

    private suspend fun clearProfilesWhoseLinkChanged(current: PlexAccount?) {
        if (current == null) return
        val links = current.links
        val previous = knownLinks
        knownLinks = links
        if (previous == null) return
        val changed = (previous.keys + links.keys).filter { previous[it].identity() != links[it].identity() }
        changed.forEach { id ->
            val profile = ProfileId(id)
            val oldId = current.cacheIdFor(profile, previous[id])
            clearMemos(oldId)
            cache.clearProfile(oldId)
            if (current.isLinked(profile)) scope.launch { refreshContinue(profile, 0) }
        }
    }

    private fun PlexUserLink?.identity() = this?.let { it.uuid to it.admin }

    suspend fun signOut() {
        clearMemos()
        cache.clearAll()
    }

    private fun clearMemos(profileId: String? = null) {
        listOf(richMemo, relatedMemo, collectionMemo).forEach { if (profileId == null) it.clear() else it.clearProfile(profileId) }
    }

    private fun PlexAccount.readableCacheId(profile: ProfileId, flags: Set<String>): String? {
        if (profile.value in flags || (tokenFor(profile) == null && userTokenFor(profile) == null)) return null
        return cacheIdFor(profile)
    }

    internal fun cacheId(profile: ProfileId): Flow<String?> =
        combine(cacheAccount, flagged) { current, flags -> current?.readableCacheId(profile, flags) }.distinctUntilChanged()

    override fun continueWatching(profile: ProfileId): Flow<List<PlexItem>> =
        observeListOrEmpty(ListKeys.CONTINUE, profile)

    override fun recent(profile: ProfileId): Flow<List<PlexItem>> = observeListOrEmpty(ListKeys.RECENT, profile)

    override fun unwatched(profile: ProfileId): Flow<List<PlexItem>> = observeListOrEmpty(ListKeys.UNWATCHED, profile)

    private fun observeListOrEmpty(listKey: String, profile: ProfileId): Flow<List<PlexItem>> =
        observeList(listKey, profile).map { it.orEmpty() }

    override fun library(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> =
        observeList(ListKeys.library(kind), profile)

    override fun recentlyPlayed(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> =
        observeList(ListKeys.recentlyPlayed(kind), profile).map { items ->
            items?.filter { (it.lastViewedAt ?: 0L) > 0 }?.sortedByDescending { it.lastViewedAt }
        }

    override fun children(ratingKey: String, profile: ProfileId): Flow<List<PlexItem>?> =
        observeList(ListKeys.children(ratingKey), profile)

    override fun item(ratingKey: String, profile: ProfileId): Flow<PlexItem?> =
        cacheId(profile).flatMapLatest { if (it != null) cache.observeItem(it, ratingKey) else flowOf(null) }

    private fun observeList(listKey: String, profile: ProfileId): Flow<List<PlexItem>?> =
        cacheId(profile).flatMapLatest { if (it != null) cache.observeList(it, listKey) else flowOf(null) }

    suspend fun sessions(): List<PlexSession>? {
        val current = account.first() ?: return null
        return withServerToken(
            current,
            profileScoped = false,
            bypassCooldown = false,
            block = { it.sessions() },
            rejectionSignsOut = false,
        ) { current.secrets.serverToken }?.value
    }

    internal fun viewer(profile: ProfileId): Flow<PlexViewer?> =
        combine(account, flagged) { current, flags ->
            current?.viewer(profile)?.takeUnless { profile.value in flags }
        }.distinctUntilChanged()

    internal fun libraryViewer(profile: ProfileId): Flow<PlexViewer?> =
        combine(viewer(profile), cacheAccount) { current, cached ->
            current?.takeIf { it == cached?.viewer(profile) }
        }.distinctUntilChanged()

    internal suspend fun playback(ratingKey: String, viewer: PlexViewer): PlexPlayback? =
        withServer(viewer.profile, bypassCooldown = true, expected = viewer) { it.playback(ratingKey) }?.value

    internal suspend fun <T> browse(viewer: PlexViewer, block: suspend (PlexServerApi) -> T): T? =
        withServer(viewer.profile, expected = viewer, block = block)?.value

    internal suspend fun nextEpisode(item: PlexItem, viewer: PlexViewer): PlexItem? =
        withServer(viewer.profile, expected = viewer) { server -> followingEpisode(item, server::children) }?.value

    override suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long) {
        refreshList(ListKeys.CONTINUE, profile, maxAgeMs) { it.continueWatching() }
    }

    override suspend fun refreshRecent(profile: ProfileId, maxAgeMs: Long) {
        var sections: List<PlexSection>? = null
        suspend fun sectionsOf(api: PlexServerApi) = sections ?: api.sections().also { sections = it }
        refreshList(ListKeys.RECENT, profile, maxAgeMs) { api ->
            sectionsOf(api).filter { it.kind in LIBRARY_KINDS }.flatMap { api.recentlyAdded(it) }
        }
        refreshList(ListKeys.UNWATCHED, profile, maxAgeMs) { api ->
            sectionsOf(api).filter { it.kind == PlexKind.MOVIE }.flatMap { api.unwatchedMovies(it) }
        }
    }

    override suspend fun refreshChildren(ratingKey: String, profile: ProfileId, maxAgeMs: Long) {
        refreshList(ListKeys.children(ratingKey), profile, maxAgeMs) { it.children(ratingKey) }
    }

    override suspend fun refreshRecentlyPlayed(kind: PlexKind, profile: ProfileId) {
        val expected = viewer(profile).first() ?: return
        val key = ListKeys.recentlyPlayed(kind)
        lockFor(key).withLock {
            val items = withServer(profile, bypassCooldown = true, expected = expected) { api ->
                api.sections().filter { it.kind == kind }.flatMap { api.recentlyPlayed(it) }
                    .sortedByDescending { it.lastViewedAt }
                    .distinctBy { it.ratingKey }
                    .take(RECENTLY_PLAYED_LIMIT)
            } ?: return
            cache.replaceList(items.cacheId, key, items.value, clock())
        }
    }

    private suspend fun refreshList(
        listKey: String,
        profile: ProfileId,
        maxAgeMs: Long,
        fetch: suspend (PlexServerApi) -> List<PlexItem>,
    ) {
        lockFor(listKey).withLock {
            if (isFresh(listKey, profile, maxAgeMs)) return
            val items = withServer(profile, bypassCooldown = maxAgeMs == 0L, block = fetch) ?: return
            cache.replaceList(items.cacheId, listKey, items.value, clock())
        }
    }

    override suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long) {
        lockFor(LIBRARIES_LOCK).withLock {
            val stale = LIBRARY_KINDS.filterNot { isFresh(ListKeys.library(it), profile, maxAgeMs) }
            if (stale.isEmpty()) return
            val fetched = withServer(profile) { api ->
                val sections = api.sections()
                stale.associateWith { kind ->
                    sections.filter { it.kind == kind }.flatMap { api.sectionItems(it) }
                }
            } ?: return
            fetched.value.forEach { (kind, items) -> cache.replaceList(fetched.cacheId, ListKeys.library(kind), items, clock()) }
        }
    }

    override suspend fun refreshItem(ratingKey: String, profile: ProfileId, includeOnDeck: Boolean): ItemRefresh {
        val fetched = withServer(profile) { it.detail(ratingKey, includeOnDeck) } ?: return ItemRefresh.Failed
        val detail = fetched.value
        if (detail == null) {
            cache.removeFromLists(fetched.cacheId, ratingKey)
            return ItemRefresh.NotFound
        }
        cache.upsertItem(fetched.cacheId, detail.item)
        detail.rich?.let { richMemo.put(fetched.cacheId, ratingKey, it) }
        return ItemRefresh.Ok(detail)
    }

    override fun cachedRich(ratingKey: String, profile: ProfileId): PlexRichDetail? =
        cacheAccount.value?.readableCacheId(profile, flagged.value)?.let { richMemo.get(it, ratingKey) }

    override suspend fun related(ratingKey: String, profile: ProfileId): List<RelatedRow> =
        enrich(profile, relatedMemo, ratingKey) { api ->
            val hubs = pickRelatedHubs(api.relatedHubs(ratingKey)).map { hub -> hub.withItems(api) }
            relatedRows(hubs, ratingKey)
        }.orEmpty()

    private suspend fun PlexHub.withItems(api: PlexServerApi): PlexHub {
        if (items.isNotEmpty() || key == null) return this
        return try {
            copy(items = api.hubItems(key))
        } catch (e: IOException) {
            this
        }
    }

    override suspend fun collection(sectionKey: String, collection: PlexTag, kind: PlexKind, profile: ProfileId): List<PlexItem> {
        val id = collection.id ?: return emptyList()
        val memoKey = "$sectionKey/$id/${kind.apiType}"
        return enrich(profile, collectionMemo, memoKey) { it.sectionFiltered(sectionKey, "collection=$id", kind) }.orEmpty()
    }

    /**
     * Optional page rows: one [RELATED_TIMEOUT_MS] budget over the known server and token, and no failure
     * here may reprobe, rediscover, start a reconnect cooldown or change [status].
     */
    private suspend fun <T> enrich(profile: ProfileId, memo: PlexMemo<T>, key: String, block: suspend (PlexServerApi) -> T): T? {
        val current = account.first() ?: return null
        val id = current.readableCacheId(profile, flagged.value) ?: return null
        memo.get(id, key)?.let { return it }
        if (current.secrets == rejected) return null
        val uri = mutableServerUri.value ?: current.server.preferredUri ?: return null
        val token = current.tokenFor(profile) ?: knownDerivedToken(profile, current) ?: return null
        return withTimeoutOrNull(RELATED_TIMEOUT_MS) {
            try {
                withContext(io) { block(serverFor(uri, token)) }
            } catch (e: IOException) {
                null
            } catch (e: SerializationException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
        }?.also { memo.put(id, key, it) }
    }

    private fun knownDerivedToken(profile: ProfileId, current: PlexAccount): String? {
        val userToken = current.userTokenFor(profile) ?: return null
        return synchronized(derivedTokens) { derivedTokens[profile.value] }?.takeIf { it.first == userToken }?.second
    }

    override suspend fun setWatched(item: PlexItem, watched: Boolean, profile: ProfileId): Boolean {
        val fetched = withServer(profile) { it.setWatched(item.ratingKey, watched) } ?: return false
        cache.upsertItem(fetched.cacheId, item.withWatched(watched))
        refreshContinue(profile, 0)
        return true
    }

    override suspend fun selectStreams(partId: Long, audio: Long?, subtitle: Long?, profile: ProfileId): Boolean =
        withServer(profile) { it.selectStreams(partId, audio, subtitle) } != null

    private fun PlexItem.withWatched(watched: Boolean) = copy(
        viewCount = if (watched) maxOf(viewCount, 1) else 0,
        viewOffsetMs = 0,
        lastViewedAt = if (watched) clock() else lastViewedAt,
        viewedLeafCount = if (kind == PlexKind.SHOW) (if (watched) leafCount else 0) else viewedLeafCount,
    )

    private suspend fun isFresh(listKey: String, profile: ProfileId, maxAgeMs: Long): Boolean {
        val id = cacheAccount.value?.readableCacheId(profile, flagged.value) ?: return false
        val fetchedAt = cache.fetchedAt(id, listKey) ?: return false
        return clock() - fetchedAt < maxAgeMs
    }

    private fun lockFor(key: String): Mutex = synchronized(locks) { locks.getOrPut(key) { Mutex() } }

    private suspend fun <T> withServer(
        profile: ProfileId,
        bypassCooldown: Boolean = false,
        expected: PlexViewer? = null,
        block: suspend (PlexServerApi) -> T,
    ): ProfileFetch<T>? {
        val current = account.first() ?: return null
        if (expected != null && current.viewer(profile) != expected) return null
        if (!current.isLinked(profile)) return skipped("profile isn't linked to Plex")
        if (profile.value in flagged.value) return skipped("profile needs relinking")
        val ownToken = current.tokenFor(profile)
        val profileScoped = ownToken == null || current.usesProfileToken(profile)
        val fetched = withServerToken(
            current,
            profileScoped,
            bypassCooldown,
            block,
            recover = { recoverProfile(profile, current, ownToken, bypassCooldown, block) },
        ) { ownToken ?: deriveServerToken(profile, current) } ?: return null
        if (expected != null && account.first()?.viewer(profile) != expected) return null
        return ProfileFetch(current.cacheIdFor(profile), fetched.value)
    }

    private fun skipped(reason: String): Nothing? {
        Log.d(TAG, "Skipped a Plex request: $reason")
        return null
    }

    private suspend fun <T> withServerToken(
        current: PlexAccount,
        profileScoped: Boolean,
        bypassCooldown: Boolean,
        block: suspend (PlexServerApi) -> T,
        recover: suspend () -> Fetched<T>? = { null },
        rejectionSignsOut: Boolean = true,
        tokenSource: suspend () -> String?,
    ): Fetched<T>? {
        if (!profileScoped && current.secrets == rejected) return null
        try {
            val token = tokenSource() ?: return null
            connect(current, token, bypassCooldown, block)?.let {
                if (!profileScoped) mutableStatus.value = PlexStatus.Ready
                return it
            }
        } catch (e: PlexUnauthorizedException) {
            if (profileScoped) return recover()
            if (!rejectionSignsOut) return null
            rejected = current.secrets
            mutableStatus.value = PlexStatus.NeedsSignIn
            Log.d(TAG, redact("Plex rejected the token", current.secrets))
            return null
        } catch (e: IOException) {
            Log.d(TAG, redact("Plex request failed: $e", current.secrets))
            if (!profileScoped) mutableStatus.value = PlexStatus.Unreachable
            return null
        }
        if (!profileScoped) mutableStatus.value = PlexStatus.Unreachable
        return null
    }

    private suspend fun <T> connect(
        current: PlexAccount,
        token: String,
        bypassCooldown: Boolean,
        block: suspend (PlexServerApi) -> T,
    ): Fetched<T>? {
        val start = mutableServerUri.value ?: current.server.preferredUri
        start?.let { attempt(it, token, block) }?.let { return it }
        return reconnect(start, current, token, bypassCooldown, block)
    }

    private suspend fun <T> recoverProfile(
        profile: ProfileId,
        current: PlexAccount,
        rejectedToken: String?,
        bypassCooldown: Boolean,
        block: suspend (PlexServerApi) -> T,
    ): Fetched<T>? {
        val fresh = if (rejectedToken == null) null else try {
            refetchServerToken(profile, current)?.takeIf { it != rejectedToken }
        } catch (e: PlexUnauthorizedException) {
            null
        } catch (e: IOException) {
            null
        }
        if (fresh != null) {
            try {
                connect(current, fresh, bypassCooldown, block)?.let { return it }
            } catch (e: PlexUnauthorizedException) {
                Log.d(TAG, "Plex rejected the re-derived profile token")
            } catch (e: IOException) {
                return null
            }
        }
        if (current.links to current.profileTokens == linkSnapshot) flagForRelink(profile)
        Log.d(TAG, "Plex rejected a profile token")
        return null
    }

    private fun flagForRelink(profile: ProfileId) {
        flagged.update { it + profile.value }
    }

    private suspend fun deriveServerToken(profile: ProfileId, current: PlexAccount): String? {
        val userToken = current.userTokenFor(profile)
        if (userToken == null) {
            flagForRelink(profile)
            return null
        }
        synchronized(derivedTokens) { derivedTokens[profile.value] }
            ?.takeIf { it.first == userToken }?.let { return it.second }
        val derived = refetchServerToken(profile, current)
        if (derived == null && stillUses(profile, userToken)) flagForRelink(profile)
        return derived
    }

    private suspend fun stillUses(profile: ProfileId, userToken: String): Boolean =
        account.first()?.userTokenFor(profile) == userToken

    private suspend fun refetchServerToken(profile: ProfileId, current: PlexAccount): String? {
        val userToken = current.userTokenFor(profile) ?: return null
        val derived = serverAccessToken(tv.resources(userToken), current.server.machineId) ?: return null
        if (!stillUses(profile, userToken)) return null
        synchronized(derivedTokens) { derivedTokens[profile.value] = userToken to derived }
        try {
            saveProfileServerToken(profile, userToken, derived)
        } catch (e: IOException) {
            Log.d(TAG, "Could not save the Plex server token")
        }
        return derived
    }

    private suspend fun <T> reconnect(
        failedUri: String?,
        current: PlexAccount,
        token: String,
        bypassCooldown: Boolean,
        block: suspend (PlexServerApi) -> T,
    ): Fetched<T>? = reconnectLock.withLock {
        mutableServerUri.value?.takeIf { it != failedUri }?.let { attempt(it, token, block) }?.let { return it }
        if (!bypassCooldown && clock() < reconnectAllowedAt) return skipped("waiting out the reconnect cooldown")
        reprobe(current.server.connections, current, token, block)?.let { return it }
        rediscover(current, token, block)?.let { return it }
        reconnectAllowedAt = clock() + RECONNECT_COOLDOWN_MS
        null
    }

    private suspend fun <T> attempt(uri: String, token: String, block: suspend (PlexServerApi) -> T): Fetched<T>? = try {
        val result = withContext(io) { block(serverFor(uri, token)) }
        mutableServerUri.value = uri
        Fetched(result)
    } catch (e: PlexUnauthorizedException) {
        throw e
    } catch (e: IOException) {
        null
    } catch (e: IllegalArgumentException) {
        Log.d(TAG, "Plex request to $uri failed: $e")
        null
    }

    private suspend fun <T> reprobe(
        candidates: List<String>,
        current: PlexAccount,
        token: String,
        block: suspend (PlexServerApi) -> T,
    ): Fetched<T>? {
        val uri = prober.firstReachable(candidates, current.server.machineId) ?: return null
        val result = attempt(uri, token, block) ?: return null
        saveIfChanged(current.server, uri)
        return result
    }

    private suspend fun <T> rediscover(current: PlexAccount, token: String, block: suspend (PlexServerApi) -> T): Fetched<T>? {
        val resources = try {
            tv.resources(current.secrets.accountToken)
        } catch (e: PlexUnauthorizedException) {
            throw e
        } catch (e: IOException) {
            return null
        }
        val match = ownedServers(resources).firstOrNull { it.clientIdentifier == current.server.machineId } ?: return null
        val candidates = connectionCandidates(match)
        val uri = prober.firstReachable(candidates, current.server.machineId) ?: return null
        val result = attempt(uri, token, block) ?: return null
        saveQuietly(match.toServerConfig(uri))
        return result
    }

    private suspend fun saveIfChanged(server: PlexServerConfig, uri: String) {
        if (server.preferredUri != uri) saveQuietly(server.copy(preferredUri = uri))
    }

    private suspend fun saveQuietly(config: PlexServerConfig) {
        try {
            saveServer(config)
        } catch (e: IOException) {
            Log.d(TAG, "Could not save the Plex server address")
        }
    }

    private companion object {
        const val LIBRARIES_LOCK = "libraries"
        const val RECONNECT_COOLDOWN_MS = 30_000L
    }
}
