package com.garulf.overwatch.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakePlayDefaultDao(initial: List<PlayDefaultEntity> = emptyList()) : PlayDefaultDao {
    val rows = MutableStateFlow(initial)

    override fun observe(profileId: String, itemKey: String): Flow<String?> =
        rows.map { list -> list.firstOrNull { it.profileId == profileId && it.itemKey == itemKey }?.option }

    override suspend fun all(): List<PlayDefaultEntity> = rows.value

    override suspend fun upsert(entity: PlayDefaultEntity) {
        rows.value = rows.value.filterNot { it.profileId == entity.profileId && it.itemKey == entity.itemKey } + entity
    }

    override suspend fun deleteProfile(profileId: String) {
        rows.value = rows.value.filter { it.profileId != profileId }
    }

    override suspend fun clearPlex(profileId: String) {
        rows.value = rows.value.filterNot { it.profileId == profileId && it.itemKey.startsWith("plex:") }
    }

    override suspend fun clearPlexAll() {
        rows.value = rows.value.filterNot { it.itemKey.startsWith("plex:") }
    }

    override suspend fun insertAll(entities: List<PlayDefaultEntity>) {
        rows.value = rows.value + entities
    }
}
