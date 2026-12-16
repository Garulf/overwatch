package com.garulf.overwatch.youtube

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import java.io.IOException
import java.net.URISyntaxException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

const val READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
private const val ALLOW_LISTINGS = "Allow TV listings in Settings > Integrations > YouTube."
private const val PROVIDER_ERROR = "Couldn't read this TV's YouTube recommendations."
private val watchHosts = setOf("www.youtube.com", "youtube.com", "m.youtube.com")
private val videoId = Regex("[A-Za-z0-9_-]{11}")

data class YouTubeRecommendations(
    val videos: List<YouTubeVideo> = emptyList(),
    val note: String? = null,
    val subscriptions: List<YouTubeVideo> = emptyList(),
    val allVideos: List<YouTubeVideo> = videos + subscriptions,
)

internal fun Context.canReadTvListings() =
    checkSelfPermission(READ_TV_LISTINGS) == PackageManager.PERMISSION_GRANTED

internal class YouTubeListings(
    private val preferences: DataStore<Preferences>,
    private val allowed: () -> Boolean,
    private val channels: () -> Cursor? = { null },
    private val changes: Flow<Unit> = flowOf(Unit),
    private val query: () -> Cursor?,
) {
    private fun key(profile: ProfileId) = booleanPreferencesKey("youtube_previews:${profile.value}")

    fun enabled(profile: ProfileId) = preferences.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { it[key(profile)] == true }.distinctUntilChanged()

    suspend fun setEnabled(profile: ProfileId, enabled: Boolean) {
        preferences.edit { prefs ->
            if (enabled) prefs[key(profile)] = true else prefs.remove(key(profile))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(profile: ProfileId): Flow<YouTubeRecommendations> = enabled(profile).flatMapLatest { on ->
        if (on && allowed()) changes.map { read() } else flowOf(unavailable(on))
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun load(profile: ProfileId): YouTubeRecommendations = withContext(Dispatchers.IO) {
        if (enabled(profile).first()) read() else unavailable(false)
    }

    private fun unavailable(enabled: Boolean) = YouTubeRecommendations(
        note = if (enabled) ALLOW_LISTINGS else "Turn on YouTube recommendations in Settings > Integrations > YouTube.",
    )

    private fun read(): YouTubeRecommendations = try {
        if (!allowed()) unavailable(true) else {
            val shelves = try {
                channels()?.use { it.readYouTubeChannels() }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                // Some TV providers expose preview programs without the channel table.
                emptyMap()
            }
            val result = query()?.use { it.readYouTubePreviews(shelves) }
            if (!allowed()) unavailable(true) else result ?: YouTubeRecommendations(note = PROVIDER_ERROR)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecurityException) {
        unavailable(true)
    } catch (_: RuntimeException) {
        YouTubeRecommendations(note = PROVIDER_ERROR)
    }
}

internal fun Context.queryYouTubeChannels(): Cursor? = try {
    youTubeRows("channel", "_id", "package_name", "display_name", "system_channel_key")
} catch (e: RuntimeException) {
    if (e !is IllegalArgumentException && e !is SQLiteException) throw e
    youTubeRows("channel", "_id", "package_name", "display_name")
}

internal fun Context.queryYouTubePreviews(): Cursor? {
    val columns = arrayOf("package_name", "intent_uri", "title", "author", "duration_millis")
    return try {
        youTubeRows("preview_program", *columns, "channel_id", "weight")
    } catch (e: RuntimeException) {
        if (e !is IllegalArgumentException && e !is SQLiteException) throw e
        youTubeRows("preview_program", *columns)
    }
}

internal fun Context.youTubeRows(table: String, vararg fields: String): Cursor? = contentResolver.query(
    Uri.parse("content://android.media.tv/$table").buildUpon()
        .appendQueryParameter("package", YOUTUBE_TV_PACKAGE).build(),
    fields, null, null, null,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun Context.youTubeListingChanges(vararg tables: String): Flow<Unit> = callbackFlow<Boolean> {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            trySend(false)
        }
    }
    try {
        for (table in tables) {
            contentResolver.registerContentObserver(Uri.parse("content://android.media.tv/$table"), true, observer)
        }
    } catch (_: RuntimeException) {
        // A provider that refuses observers can still be queried on resume.
    }
    trySend(true)
    awaitClose { runCatching { contentResolver.unregisterContentObserver(observer) } }
}.conflate().mapLatest { initial ->
    // YouTube deletes the old programs before inserting the new ones one at a time.
    if (!initial) delay(300)
    Unit
}

internal fun listingVideoId(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    // Only take a video ID. Never forward provider intents, components or extras.
    return try {
        val data = Intent.parseUri(raw, Intent.URI_INTENT_SCHEME).data ?: return null
        if (data.scheme != "https" || data.authority !in watchHosts || data.path != "/watch") return null
        data.getQueryParameters("v").singleOrNull()?.takeIf(videoId::matches)
    } catch (_: URISyntaxException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}
