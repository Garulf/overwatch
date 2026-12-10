package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.garulf.overwatch.steam.SteamAssets

@Entity
data class SteamAssetsEntity(
    @PrimaryKey val appId: Int,
    val capsule: String?,
    val header: String?,
    val hero: String?,
    val logo: String?,
    val fetchedAt: Long,
)

fun SteamAssets.toEntity(fetchedAt: Long) = SteamAssetsEntity(appId, capsule, header, hero, logo, fetchedAt)

fun SteamAssetsEntity.toAssets() = SteamAssets(appId, capsule, header, hero, logo)
