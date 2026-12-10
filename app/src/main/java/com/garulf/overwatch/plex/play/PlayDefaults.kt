package com.garulf.overwatch.plex.play

import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.data.RoomEnumDefaultStore
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

interface PlayDefaultStore {
    fun observe(profileId: String, itemKey: String): Flow<PlayOption?>
    suspend fun set(profileId: String, itemKey: String, option: PlayOption)
    suspend fun all(): List<PlayDefaultEntity>
    suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>)
}

@Serializable
data class PlayDefaultEntry(val itemKey: String, val option: String)

fun defaultKey(item: PlexItem): String =
    if (item.kind == PlexKind.EPISODE && item.grandparentRatingKey != null) {
        "plex:${item.grandparentRatingKey}"
    } else {
        item.itemKey
    }

fun PlayDefaultEntity.toEntry(): PlayDefaultEntry = PlayDefaultEntry(itemKey, option)

fun PlayDefaultEntry.toEntity(profileId: String) = PlayDefaultEntity(profileId, itemKey, option)

class RoomPlayDefaultStore(private val dao: PlayDefaultDao) : PlayDefaultStore {
    private val options = RoomEnumDefaultStore(dao, PlayOption.entries)

    override fun observe(profileId: String, itemKey: String): Flow<PlayOption?> = options.observe(profileId, itemKey)

    override suspend fun set(profileId: String, itemKey: String, option: PlayOption) = options.set(profileId, itemKey, option)

    suspend fun clearPlex(profileId: String) = dao.clearPlex(profileId)

    override suspend fun all(): List<PlayDefaultEntity> = dao.all()

    override suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>) =
        dao.replaceProfile(profileId, defaults)
}
