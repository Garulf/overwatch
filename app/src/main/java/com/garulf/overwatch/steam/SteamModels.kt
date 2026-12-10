package com.garulf.overwatch.steam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class GamesEnvelope(val response: GamesResponse = GamesResponse())

@Serializable
internal data class GamesResponse(
    @SerialName("game_count") val gameCount: Int? = null,
    val games: List<GameDto>? = null,
)

@Serializable
internal data class GameDto(
    val appid: Int,
    val name: String? = null,
    @SerialName("playtime_forever") val playtimeForever: Int = 0,
    @SerialName("playtime_2weeks") val playtime2Weeks: Int = 0,
    @SerialName("rtime_last_played") val rtimeLastPlayed: Long = 0,
) {
    fun toGame() = SteamGame(
        appId = appid,
        name = name?.takeIf { it.isNotBlank() } ?: "App $appid",
        playtimeForeverMin = playtimeForever,
        playtime2WeeksMin = playtime2Weeks,
        lastPlayedAt = rtimeLastPlayed.takeIf { it > 0 }?.let { it * 1000 },
    )
}

@Serializable
internal data class SummariesEnvelope(val response: SummariesResponse = SummariesResponse())

@Serializable
internal data class SummariesResponse(val players: List<PlayerDto> = emptyList())

@Serializable
internal data class PlayerDto(
    val steamid: String,
    val gameextrainfo: String? = null,
    val gameid: String? = null,
) {
    fun toPresence() = SteamPresence(
        steamId = steamid,
        game = gameextrainfo?.takeIf { it.isNotBlank() },
        appId = gameid?.toIntOrNull(),
    )
}

@Serializable
internal data class StoreItemsEnvelope(val response: StoreItemsResponse = StoreItemsResponse())

@Serializable
internal data class StoreItemsResponse(@SerialName("store_items") val storeItems: List<StoreItemDto> = emptyList())

@Serializable
internal data class StoreItemDto(val appid: Int, val assets: AssetsDto? = null)

@Serializable
internal data class AssetsDto(
    @SerialName("asset_url_format") val assetUrlFormat: String? = null,
    @SerialName("library_capsule") val libraryCapsule: String? = null,
    val header: String? = null,
    @SerialName("library_hero") val libraryHero: String? = null,
    @SerialName("library_logo") val libraryLogo: String? = null,
)

data class SteamPresence(val steamId: String, val game: String?, val appId: Int?)
