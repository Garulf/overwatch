package com.garulf.overwatch.data

import androidx.room.Entity
import com.garulf.overwatch.steam.SteamGame

@Entity(primaryKeys = ["profileId", "appId"])
data class SteamGameEntity(
    val profileId: String,
    val appId: Int,
    val name: String,
    val playtimeForeverMin: Int,
    val playtime2WeeksMin: Int,
    val lastPlayedAt: Long?,
)

fun SteamGame.toEntity(profileId: String) =
    SteamGameEntity(profileId, appId, name, playtimeForeverMin, playtime2WeeksMin, lastPlayedAt)

fun SteamGameEntity.toGame() = SteamGame(appId, name, playtimeForeverMin, playtime2WeeksMin, lastPlayedAt)
