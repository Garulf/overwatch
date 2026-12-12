package com.garulf.overwatch.steam

import android.util.Log
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

interface SteamWebApi {
    suspend fun ownedGames(key: SteamApiKey, steamId: String): OwnedGames
    suspend fun recentlyPlayed(key: SteamApiKey, steamId: String): List<SteamGame>
    suspend fun assets(appIds: List<Int>): List<SteamAssets>
    suspend fun summaries(key: SteamApiKey, steamIds: List<String>): List<SteamPresence>

    suspend fun storeItems(appIds: List<Int>): List<SteamStoreItem> =
        assets(appIds).map { SteamStoreItem(it, SteamStoreInfo(it.appId)) }

    suspend fun tagList(haveVersionHash: String?): SteamTagList = SteamTagList(null, emptyMap())
}

private const val ITEMS_PER_REQUEST = 50
private const val FILENAME_TOKEN = "\${FILENAME}"
private const val STORE_TAG_COUNT = 20
private const val FULL_CONTROLLER_CATEGORY = 28
private const val PARTIAL_CONTROLLER_CATEGORY = 18

class SteamWebClient(
    httpClient: () -> OkHttpClient,
    private val base: HttpUrl = "https://api.steampowered.com/".toHttpUrl(),
    private val cdnBase: String = STEAM_CDN_BASE,
) : SteamWebApi {
    private val http by lazy(httpClient)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override suspend fun ownedGames(key: SteamApiKey, steamId: String): OwnedGames {
        val url = base.newBuilder()
            .addPathSegments("IPlayerService/GetOwnedGames/v1/")
            .addQueryParameter("key", key.value)
            .addQueryParameter("steamid", steamId)
            .addQueryParameter("include_appinfo", "1")
            .addQueryParameter("include_played_free_games", "1")
            .addQueryParameter("format", "json")
            .build()
        val response = get(url, GamesEnvelope.serializer()).response
        val visible = response.games != null || response.gameCount != null
        return OwnedGames(response.games.orEmpty().map { it.toGame() }, visible)
    }

    override suspend fun recentlyPlayed(key: SteamApiKey, steamId: String): List<SteamGame> {
        val url = base.newBuilder()
            .addPathSegments("IPlayerService/GetRecentlyPlayedGames/v1/")
            .addQueryParameter("key", key.value)
            .addQueryParameter("steamid", steamId)
            .addQueryParameter("count", "0")
            .addQueryParameter("format", "json")
            .build()
        return get(url, GamesEnvelope.serializer()).response.games.orEmpty().map { it.toGame() }
    }

    override suspend fun summaries(key: SteamApiKey, steamIds: List<String>): List<SteamPresence> {
        val url = base.newBuilder()
            .addPathSegments("ISteamUser/GetPlayerSummaries/v2/")
            .addQueryParameter("key", key.value)
            .addQueryParameter("steamids", steamIds.joinToString(","))
            .addQueryParameter("format", "json")
            .build()
        return get(url, SummariesEnvelope.serializer()).response.players.map { it.toPresence() }
    }

    override suspend fun assets(appIds: List<Int>): List<SteamAssets> = storeItems(appIds).map { it.assets }

    override suspend fun storeItems(appIds: List<Int>): List<SteamStoreItem> =
        appIds.chunked(ITEMS_PER_REQUEST).flatMap { batch ->
            val url = base.newBuilder()
                .addPathSegments("IStoreBrowseService/GetItems/v1/")
                .addQueryParameter("input_json", itemsInput(batch))
                .build()
            get(url, StoreItemsEnvelope.serializer()).response.storeItems.map { SteamStoreItem(it.toAssets(), it.toInfo()) }
        }

    override suspend fun tagList(haveVersionHash: String?): SteamTagList {
        val url = base.newBuilder()
            .addPathSegments("IStoreService/GetTagList/v1/")
            .addQueryParameter("language", "english")
            .apply { haveVersionHash?.let { addQueryParameter("have_version_hash", it) } }
            .build()
        val response = get(url, TagListEnvelope.serializer()).response
        return SteamTagList(response.versionHash, response.tags.filter { it.name.isNotBlank() }.associate { it.tagid to it.name })
    }

    private fun itemsInput(appIds: List<Int>): String = buildJsonObject {
        put("ids", buildJsonArray { appIds.forEach { add(buildJsonObject { put("appid", it) }) } })
        putJsonObject("context") {
            put("language", "english")
            put("country_code", "US")
        }
        putJsonObject("data_request") {
            put("include_assets", true)
            put("include_basic_info", true)
            put("include_tag_count", STORE_TAG_COUNT)
            put("include_release", true)
            put("include_reviews", true)
        }
    }.toString()

    private fun StoreItemDto.toInfo(): SteamStoreInfo {
        val basic = basicInfo
        val controllerIds = categories?.controller.orEmpty()
        return SteamStoreInfo(
            appId = appid,
            description = basic?.shortDescription?.takeIf { it.isNotBlank() },
            developers = basic?.developers.names(),
            publishers = basic?.publishers.names(),
            franchises = basic?.franchises.names(),
            releasedAt = release?.steamReleaseDate?.takeIf { it > 0 }?.times(1000),
            reviewPercent = reviews?.summary?.percentPositive,
            reviewLabel = reviews?.summary?.label?.takeIf { it.isNotBlank() },
            tags = tags.map { SteamTagWeight(it.tagid, it.weight) },
            controller = when {
                FULL_CONTROLLER_CATEGORY in controllerIds -> ControllerSupport.FULL
                PARTIAL_CONTROLLER_CATEGORY in controllerIds -> ControllerSupport.PARTIAL
                else -> null
            },
        )
    }

    private fun List<NamedDto>?.names(): List<String> = orEmpty().mapNotNull { it.name?.takeIf(String::isNotBlank) }

    private fun StoreItemDto.toAssets(): SteamAssets {
        val a = assets
        return SteamAssets(
            appId = appid,
            capsule = assetUrl(a, a?.libraryCapsule),
            header = assetUrl(a, a?.header),
            hero = assetUrl(a, a?.libraryHero),
            logo = assetUrl(a, a?.libraryLogo),
        )
    }

    private fun assetUrl(assets: AssetsDto?, filename: String?): String? {
        val format = assets?.assetUrlFormat ?: return null
        return filename?.let { cdnBase + format.replace(FILENAME_TOKEN, it) }
    }

    private suspend fun <T> get(url: HttpUrl, serializer: KSerializer<T>): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()
        Log.d("Steam", "${request.method} ${request.url.encodedPath}")
        http.newCall(request).execute().use { response ->
            when {
                response.code == 401 || response.code == 403 -> throw SteamApiException.Unauthorized()
                response.code == 429 -> throw SteamApiException.RateLimited()
                !response.isSuccessful -> throw SteamApiException.Http(response.code)
            }
            try {
                json.decodeFromString(serializer, response.body.string())
            } catch (e: SerializationException) {
                throw IOException("Steam sent an unreadable response")
            }
        }
    }
}
