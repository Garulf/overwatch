package com.garulf.overwatch.plex

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

fun plexItem(
    ratingKey: String,
    kind: PlexKind = PlexKind.MOVIE,
    viewOffsetMs: Long = 0,
    viewCount: Int = 0,
) = PlexItem(
    ratingKey = ratingKey, kind = kind, title = "Title $ratingKey", titleSort = null, year = null, summary = null,
    thumb = null, art = null, durationMs = null, addedAt = null, sectionKey = null, parentRatingKey = null,
    grandparentRatingKey = null, parentTitle = null, grandparentTitle = null, grandparentThumb = null,
    grandparentArt = null, index = null, parentIndex = null, leafCount = null, childCount = null,
    resolution = null, viewOffsetMs = viewOffsetMs, viewCount = viewCount, lastViewedAt = null, viewedLeafCount = null,
)

class InMemoryPlexCache : PlexCache {
    private data class State(
        val lists: Map<Pair<String, String>, List<String>> = emptyMap(),
        val items: Map<Pair<String, String>, PlexItem> = emptyMap(),
        val fetched: Map<Pair<String, String>, Long> = emptyMap(),
    )

    private val state = MutableStateFlow(State())
    var clearCount = 0
        private set

    override fun observeList(profileId: String, listKey: String): Flow<List<PlexItem>?> = state.map { s ->
        val key = profileId to listKey
        if (key !in s.fetched) null
        else s.lists[key].orEmpty().mapNotNull { s.items[profileId to it] }
    }

    override fun observeItem(profileId: String, ratingKey: String): Flow<PlexItem?> =
        state.map { it.items[profileId to ratingKey] }

    override suspend fun replaceList(profileId: String, listKey: String, items: List<PlexItem>, fetchedAt: Long) {
        state.update { s ->
            val key = profileId to listKey
            s.copy(
                lists = s.lists + (key to items.map { it.ratingKey }),
                items = s.items + items.associateBy { profileId to it.ratingKey },
                fetched = s.fetched + (key to fetchedAt),
            )
        }
    }

    override suspend fun upsertItem(profileId: String, item: PlexItem) {
        state.update { it.copy(items = it.items + ((profileId to item.ratingKey) to item)) }
    }

    override suspend fun removeFromLists(profileId: String, ratingKey: String) {
        state.update { s ->
            s.copy(lists = s.lists.mapValues { (key, keys) -> if (key.first == profileId) keys - ratingKey else keys })
        }
    }

    override suspend fun fetchedAt(profileId: String, listKey: String): Long? = state.value.fetched[profileId to listKey]

    override suspend fun clearProfile(profileId: String) {
        state.update { s ->
            s.copy(
                lists = s.lists.filterKeys { it.first != profileId },
                items = s.items.filterKeys { it.first != profileId },
                fetched = s.fetched.filterKeys { it.first != profileId },
            )
        }
    }

    override suspend fun clearAll() {
        clearCount++
        state.value = State()
    }
}
