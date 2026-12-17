package com.garulf.overwatch.plex

import com.garulf.overwatch.data.PlexDao
import com.garulf.overwatch.data.PlexRow
import com.garulf.overwatch.data.PlexWatchEntity
import com.garulf.overwatch.data.toItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

object ListKeys {
    const val CONTINUE = "continue"
    const val RECENT = "recent"
    const val UNWATCHED = "unwatched"
    fun library(kind: PlexKind) = "library:${kind.apiType}"
    fun recentlyPlayed(kind: PlexKind) = "recentlyPlayed:${kind.apiType}"
    fun children(ratingKey: String) = "children:$ratingKey"
}

interface PlexCache {
    fun observeList(profileId: String, listKey: String): Flow<List<PlexItem>?>
    fun observeItem(profileId: String, ratingKey: String): Flow<PlexItem?>
    suspend fun replaceList(profileId: String, listKey: String, items: List<PlexItem>, fetchedAt: Long)
    suspend fun upsertItem(profileId: String, item: PlexItem)
    suspend fun removeFromLists(profileId: String, ratingKey: String)
    suspend fun fetchedAt(profileId: String, listKey: String): Long?
    suspend fun clearProfile(profileId: String)
    suspend fun clearAll()
}

class RoomPlexCache(private val dao: PlexDao) : PlexCache {
    override fun observeList(profileId: String, listKey: String): Flow<List<PlexItem>?> =
        combine(dao.observeFetchedAt(profileId, listKey), dao.observeRows(profileId, listKey)) { fetchedAt, rows ->
            if (fetchedAt == null) null else rows.map { it.toItem() }
        }

    override fun observeItem(profileId: String, ratingKey: String): Flow<PlexItem?> =
        dao.observeRow(profileId, ratingKey).map { it?.toItem() }

    override suspend fun replaceList(profileId: String, listKey: String, items: List<PlexItem>, fetchedAt: Long) =
        dao.replaceList(profileId, listKey, items, fetchedAt)

    override suspend fun upsertItem(profileId: String, item: PlexItem) = dao.upsertItem(profileId, item)

    override suspend fun removeFromLists(profileId: String, ratingKey: String) =
        dao.removeFromLists(profileId, ratingKey)

    override suspend fun fetchedAt(profileId: String, listKey: String): Long? = dao.fetchedAt(profileId, listKey)

    override suspend fun clearProfile(profileId: String) = dao.deleteProfile(profileId)

    override suspend fun clearAll() = dao.clearAll()
}

private fun PlexRow.toItem(): PlexItem {
    val watch = viewOffsetMs?.let { PlexWatchEntity("", item.ratingKey, it, viewCount ?: 0, lastViewedAt, viewedLeafCount) }
    return item.toItem(watch)
}
