package com.garulf.overwatch.data

import kotlin.enums.EnumEntries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomEnumDefaultStore<E : Enum<E>>(
    private val dao: PlayDefaultDao,
    private val entries: EnumEntries<E>,
) {
    fun observe(profileId: String, key: String): Flow<E?> =
        dao.observe(profileId, key).map { stored -> entries.firstOrNull { it.name == stored } }

    suspend fun set(profileId: String, key: String, option: E) =
        dao.upsert(PlayDefaultEntity(profileId, key, option.name))
}
