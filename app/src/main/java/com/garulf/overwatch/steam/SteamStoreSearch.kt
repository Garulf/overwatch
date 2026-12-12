package com.garulf.overwatch.steam

import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class StoreSearchItem(val type: String, val id: Int, val name: String)

interface StoreSearchApi {
    /** The store's hits for [term], an empty list when there are none, or null when the store could not be read. */
    suspend fun search(term: String): List<StoreSearchItem>?
}

@Serializable
private data class SearchEnvelope(val items: List<SearchItemDto> = emptyList())

@Serializable
private data class SearchItemDto(val type: String = "", val id: Int = 0, @SerialName("name") val name: String = "")

/** The public, unauthenticated store search. It sends the title and a fixed locale, nothing about the profile. */
class SteamStoreSearch(
    httpClient: () -> OkHttpClient,
    private val base: HttpUrl = "https://store.steampowered.com/".toHttpUrl(),
) : StoreSearchApi {
    private val http by lazy(httpClient)
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun search(term: String): List<StoreSearchItem>? = withContext(Dispatchers.IO) {
        val url = base.newBuilder()
            .addPathSegments("api/storesearch/")
            .addQueryParameter("term", term)
            .addQueryParameter("cc", "us")
            .addQueryParameter("l", "en")
            .build()
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                json.decodeFromString<SearchEnvelope>(response.body.string()).items
                    .filter { it.id > 0 && it.name.isNotBlank() }
                    .map { StoreSearchItem(it.type, it.id, it.name) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IOException && e !is SerializationException) throw e
            Log.d("SteamStoreSearch", "Store search failed: ${e.javaClass.simpleName}")
            null
        }
    }
}
