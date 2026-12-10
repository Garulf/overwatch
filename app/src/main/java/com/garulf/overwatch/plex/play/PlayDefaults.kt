package com.garulf.overwatch.plex.play

import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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

private fun parsePlayOption(name: String): PlayOption? = PlayOption.entries.firstOrNull { it.name == name }

class RoomPlayDefaultStore(private val dao: PlayDefaultDao) : PlayDefaultStore {
    override fun observe(profileId: String, itemKey: String): Flow<PlayOption?> =
        dao.observe(profileId, itemKey).map { it?.let(::parsePlayOption) }

    override suspend fun set(profileId: String, itemKey: String, option: PlayOption) =
        dao.upsert(PlayDefaultEntity(profileId, itemKey, option.name))

    suspend fun clearPlex(profileId: String) = dao.clearPlex(profileId)

    override suspend fun all(): List<PlayDefaultEntity> = dao.all()

    override suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>) =
        dao.replaceProfile(profileId, defaults)
}
