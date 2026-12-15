package com.garulf.overwatch.update

import com.garulf.overwatch.BuildConfig
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

enum class UpdateChannel { STABLE, BETA }

data class Asset(val name: String, val url: HttpUrl, val size: Long)

data class Release(
    val version: ReleaseVersion,
    val title: String,
    val notes: String,
    val publishedAt: Instant,
    val apk: Asset,
    val dm: Asset,
    val sums: Asset,
)

enum class UpdateError { NETWORK, RATE_LIMITED, DISK_FULL, VERIFY, SIGNATURE, RESTART_SIGNATURE, INSTALL }

sealed interface FeedResult {
    data class Found(val release: Release) : FeedResult
    data object Nothing : FeedResult
    data class Failed(val error: UpdateError) : FeedResult
}

fun interface ReleaseSource {
    suspend fun latest(channel: UpdateChannel): FeedResult
}

class ReleaseFeed(
    private val http: OkHttpClient,
    private val cache: FeedCache,
    private val api: HttpUrl = "https://api.github.com/".toHttpUrl(),
    private val repo: String = BuildConfig.UPDATE_REPO,
) : ReleaseSource {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun latest(channel: UpdateChannel): FeedResult {
        val results = buildList {
            add(fetch(LATEST_KEY, "releases/latest"))
            if (channel == UpdateChannel.BETA) add(fetch(PREVIEW_KEY, "releases/tags/$PREVIEW_TAG"))
        }
        val newest = results.filterIsInstance<FeedResult.Found>().maxByOrNull { it.release.version.code }
        return newest ?: results.firstOrNull { it is FeedResult.Failed } ?: FeedResult.Nothing
    }

    private suspend fun fetch(cacheKey: String, path: String): FeedResult = withContext(Dispatchers.IO) {
        val url = api.newBuilder().addPathSegments("repos/$repo/$path").build()
        val cached = cache.get(cacheKey)
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", UPDATER_USER_AGENT)
            .apply { cached?.let { header("If-None-Match", it.etag) } }
            .build()
        try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 304 && cached != null -> parse(cached.body)
                    response.code == 404 -> FeedResult.Nothing
                    response.isSuccessful -> {
                        val body = response.body.string()
                        val result = parse(body)
                        val etag = response.header("ETag")
                        if (result !is FeedResult.Failed && etag != null) runCatching { cache.put(cacheKey, etag, body) }
                        result
                    }
                    response.isRateLimited() -> FeedResult.Failed(UpdateError.RATE_LIMITED)
                    else -> FeedResult.Failed(UpdateError.NETWORK)
                }
            }
        } catch (_: IOException) {
            FeedResult.Failed(UpdateError.NETWORK)
        }
    }

    private fun okhttp3.Response.isRateLimited() =
        (code == 403 || code == 429) && header("X-RateLimit-Remaining") == "0"

    private fun parse(body: String): FeedResult {
        val dto = try {
            json.decodeFromString(ReleaseDto.serializer(), body)
        } catch (_: SerializationException) {
            return FeedResult.Failed(UpdateError.NETWORK)
        }
        return dto.toRelease()?.let { FeedResult.Found(it) } ?: FeedResult.Nothing
    }

    private companion object {
        const val LATEST_KEY = "latest"
        const val PREVIEW_KEY = "preview"
        const val PREVIEW_TAG = "release-preview"
    }
}

@Serializable
private data class ReleaseDto(
    val name: String? = null,
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String,
    val assets: List<AssetDto> = emptyList(),
) {
    fun toRelease(): Release? {
        val apk = assets.firstNotNullOfOrNull { it.versioned("apk") } ?: return null
        val dm = assets.firstNotNullOfOrNull { it.versioned("dm") } ?: return null
        val sums = assets.firstOrNull { it.name == "SHA256SUMS" }?.toAsset() ?: return null
        if (apk.first != dm.first) return null
        val publishedAt = runCatching { Instant.parse(publishedAt) }.getOrNull() ?: return null
        return Release(
            version = apk.first,
            title = name ?: apk.first.name,
            notes = body.orEmpty(),
            publishedAt = publishedAt,
            apk = apk.second,
            dm = dm.second,
            sums = sums,
        )
    }

    private fun AssetDto.versioned(extension: String): Pair<ReleaseVersion, Asset>? {
        val version = assetVersion(name, extension) ?: return null
        return toAsset()?.let { version to it }
    }
}

@Serializable
private data class AssetDto(
    val name: String,
    val size: Long,
    @SerialName("browser_download_url") val url: String,
) {
    fun toAsset(): Asset? = url.toHttpUrlOrNull()?.let { Asset(name, it, size) }
}

internal const val UPDATER_USER_AGENT = "Overwatch-updater"
