package com.garulf.overwatch.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeLaunchDao(initial: List<LaunchStat> = emptyList()) : LaunchDao {
    val rows = MutableStateFlow(initial)

    override suspend fun increment(profileId: String, itemKey: String, at: Long): Int {
        val match = rows.value.firstOrNull { it.profileId == profileId && it.itemKey == itemKey } ?: return 0
        rows.value = rows.value.map {
            if (it == match) it.copy(lastLaunchedAt = at, launchCount = it.launchCount + 1) else it
        }
        return 1
    }

    override suspend fun insert(profileId: String, itemKey: String, at: Long) {
        rows.value = rows.value + LaunchStat(profileId, itemKey, at, 1)
    }

    override suspend fun insertUncounted(profileId: String, itemKey: String, at: Long) {
        if (rows.value.any { it.profileId == profileId && it.itemKey == itemKey }) return
        rows.value = rows.value + LaunchStat(profileId, itemKey, at, 0)
    }

    override suspend fun moveForward(profileId: String, itemKey: String, at: Long) {
        rows.value = rows.value.map {
            if (it.profileId == profileId && it.itemKey == itemKey && it.lastLaunchedAt < at) it.copy(lastLaunchedAt = at) else it
        }
    }

    override suspend fun newest(profileId: String, limit: Int): List<LaunchStat> =
        rows.value.filter { it.profileId == profileId }
            .sortedWith(compareByDescending<LaunchStat> { it.lastLaunchedAt }.thenBy { it.itemKey })
            .take(limit)

    override suspend fun clearPlexStatsAll() {
        rows.value = rows.value.filterNot { it.itemKey.startsWith("plex:") }
    }

    override suspend fun deleteProfile(profileId: String) {
        rows.value = rows.value.filter { it.profileId != profileId }
    }

    override suspend fun latest(profileId: String): LaunchStat? =
        rows.value.filter { it.profileId == profileId }.maxByOrNull { it.lastLaunchedAt }

    override fun observe(profileId: String): Flow<List<LaunchStat>> =
        rows.map { list -> list.filter { it.profileId == profileId } }
}
