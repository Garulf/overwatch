package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexTag
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakePlexLibrary(vararg cached: PlexItem) : PlexLibrary {
    private val items = MutableStateFlow(cached.associateBy { it.ratingKey })
    var onRefreshItem: suspend (String) -> ItemRefresh = { ItemRefresh.Failed }
    var watchedAnswer = true
    val watchedCalls = mutableListOf<Pair<String, Boolean>>()
    val streamCalls = mutableListOf<Triple<Long, Long?, Long?>>()

    val libraryItems = MutableStateFlow<List<PlexItem>?>(null)
    val continueItems = MutableStateFlow<List<PlexItem>>(emptyList())
    val recentItems = MutableStateFlow<List<PlexItem>>(emptyList())
    val unwatchedItems = MutableStateFlow<List<PlexItem>>(emptyList())
    val recentRefreshes = mutableListOf<Long>()
    val libraryRefreshAges = mutableListOf<Long>()
    val continueRefreshes = mutableListOf<Long>()
    val childItems = MutableStateFlow<Map<String, List<PlexItem>>>(emptyMap())
    var onRefreshChildren: suspend (String) -> Unit = {}
    val childRefreshes = mutableListOf<Pair<String, Long>>()
    val itemRefreshes = mutableListOf<Pair<String, Boolean>>()

    override val status = MutableStateFlow<PlexStatus>(PlexStatus.Ready)
    override val serverUri: StateFlow<String?> = MutableStateFlow(null)
    override fun status(profile: ProfileId): Flow<PlexStatus> = status

    override fun continueWatching(profile: ProfileId): Flow<List<PlexItem>> = continueItems
    override fun recent(profile: ProfileId): Flow<List<PlexItem>> = recentItems
    override fun unwatched(profile: ProfileId): Flow<List<PlexItem>> = unwatchedItems
    override fun library(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> = libraryItems
    override fun children(ratingKey: String, profile: ProfileId): Flow<List<PlexItem>?> =
        childItems.map { it[ratingKey] }
    override fun item(ratingKey: String, profile: ProfileId): Flow<PlexItem?> = items.map { it[ratingKey] }

    override suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long) {
        continueRefreshes += maxAgeMs
    }

    override suspend fun refreshRecent(profile: ProfileId, maxAgeMs: Long) {
        recentRefreshes += maxAgeMs
    }

    var onRefreshLibraries: suspend () -> Unit = {}

    override suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long) {
        libraryRefreshAges += maxAgeMs
        onRefreshLibraries()
    }

    override suspend fun refreshChildren(ratingKey: String, profile: ProfileId, maxAgeMs: Long) {
        childRefreshes += ratingKey to maxAgeMs
        onRefreshChildren(ratingKey)
    }

    override suspend fun refreshItem(ratingKey: String, profile: ProfileId, includeOnDeck: Boolean): ItemRefresh =
        onRefreshItem(ratingKey).also { itemRefreshes += ratingKey to includeOnDeck }

    override suspend fun setWatched(item: PlexItem, watched: Boolean, profile: ProfileId): Boolean {
        watchedCalls += item.ratingKey to watched
        if (!watchedAnswer) return false
        items.update { it + (item.ratingKey to item.copy(viewCount = if (watched) 1 else 0, viewOffsetMs = 0)) }
        return true
    }

    override suspend fun selectStreams(partId: Long, audio: Long?, subtitle: Long?, profile: ProfileId): Boolean {
        streamCalls += Triple(partId, audio, subtitle)
        return true
    }

    var richDetails = mapOf<String, PlexRichDetail>()
    var relatedRows = listOf<RelatedRow>()
    var collectionItems = listOf<PlexItem>()
    val relatedCalls = mutableListOf<String>()

    override fun cachedRich(ratingKey: String, profile: ProfileId): PlexRichDetail? = richDetails[ratingKey]

    override suspend fun related(ratingKey: String, profile: ProfileId): List<RelatedRow> {
        relatedCalls += ratingKey
        return relatedRows
    }

    override suspend fun collection(sectionKey: String, collection: PlexTag, kind: PlexKind, profile: ProfileId): List<PlexItem> =
        collectionItems
}

class FakePlayDefaults : PlayDefaultStore {
    val stored = MutableStateFlow<Map<Pair<String, String>, PlayOption>>(emptyMap())

    override fun observe(profileId: String, itemKey: String): Flow<PlayOption?> =
        stored.map { it[profileId to itemKey] }

    override suspend fun set(profileId: String, itemKey: String, option: PlayOption) {
        stored.update { it + ((profileId to itemKey) to option) }
    }

    override suspend fun all(): List<PlayDefaultEntity> = emptyList()
    override suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>) = Unit
}
