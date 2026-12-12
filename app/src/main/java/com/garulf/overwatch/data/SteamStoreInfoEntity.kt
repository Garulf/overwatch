package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.garulf.overwatch.steam.ControllerSupport
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight

private const val LIST_SEPARATOR = "\n"

@Entity
data class SteamStoreInfoEntity(
    @PrimaryKey val appId: Int,
    val description: String?,
    val developers: String,
    val publishers: String,
    val franchises: String,
    val releasedAt: Long?,
    val reviewPercent: Int?,
    val reviewLabel: String?,
    val tags: String,
    val controller: String?,
    val fetchedAt: Long,
)

@Entity
data class SteamTagEntity(@PrimaryKey val tagId: Int, val name: String)

fun SteamStoreInfo.toEntity(fetchedAt: Long) = SteamStoreInfoEntity(
    appId = appId,
    description = description,
    developers = developers.joinToString(LIST_SEPARATOR),
    publishers = publishers.joinToString(LIST_SEPARATOR),
    franchises = franchises.joinToString(LIST_SEPARATOR),
    releasedAt = releasedAt,
    reviewPercent = reviewPercent,
    reviewLabel = reviewLabel,
    tags = tags.joinToString(",") { "${it.tagId}:${it.weight}" },
    controller = controller?.name,
    fetchedAt = fetchedAt,
)

fun SteamStoreInfoEntity.toInfo() = SteamStoreInfo(
    appId = appId,
    description = description,
    developers = developers.splitList(),
    publishers = publishers.splitList(),
    franchises = franchises.splitList(),
    releasedAt = releasedAt,
    reviewPercent = reviewPercent,
    reviewLabel = reviewLabel,
    tags = tags.split(',').mapNotNull { pair ->
        val id = pair.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
        SteamTagWeight(id, pair.substringAfter(':').toIntOrNull() ?: 0)
    },
    controller = controller?.let { name -> ControllerSupport.entries.firstOrNull { it.name == name } },
)

private fun String.splitList() = split(LIST_SEPARATOR).filter { it.isNotBlank() }
