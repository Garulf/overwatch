package com.garulf.overwatch.youtube

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

const val READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
private const val MAX_PREVIEWS = 100
private const val ALLOW_LISTINGS = "Allow TV listings in Settings > Integrations > YouTube."
private const val NO_PREVIEWS = "YouTube hasn't shared any playable recommendations with this TV."
private val watchHosts = setOf("www.youtube.com", "youtube.com", "m.youtube.com")
private val videoId = Regex("[A-Za-z0-9_-]{11}")

data class YouTubeRecommendations(
    val videos: List<YouTubeVideo> = emptyList(),
    val note: String? = null,
)

internal fun Context.canReadTvListings() =
    checkSelfPermission(READ_TV_LISTINGS) == PackageManager.PERMISSION_GRANTED

internal class YouTubeListings(
    private val preferences: DataStore<Preferences>,
    private val allowed: () -> Boolean,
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

    suspend fun load(profile: ProfileId): YouTubeRecommendations = withContext(Dispatchers.IO) {
        try {
            when {
                !enabled(profile).first() -> YouTubeRecommendations(note = "Turn on YouTube recommendations in Settings > Integrations > YouTube.")
                !allowed() -> YouTubeRecommendations(note = ALLOW_LISTINGS)
                else -> {
                    val rows = query()?.use { it.readVideos() }.orEmpty()
                    YouTubeRecommendations(rows, NO_PREVIEWS.takeIf { rows.isEmpty() })
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            YouTubeRecommendations(note = ALLOW_LISTINGS)
        } catch (_: RuntimeException) {
            YouTubeRecommendations(note = "Couldn't read this TV's YouTube recommendations.")
        }
    }
}

internal fun Context.queryYouTubePreviews(): Cursor? = contentResolver.query(
    Uri.parse("content://android.media.tv/preview_program").buildUpon()
        .appendQueryParameter("package", YOUTUBE_TV_PACKAGE).build(),
    arrayOf("package_name", "intent_uri", "title", "author", "duration_millis"),
    null, null, null,
)

private fun Cursor.readVideos(): List<YouTubeVideo> {
    val videos = linkedMapOf<String, YouTubeVideo>()
    val owner = getColumnIndexOrThrow("package_name")
    val link = getColumnIndexOrThrow("intent_uri")
    val name = getColumnIndexOrThrow("title")
    val author = getColumnIndex("author")
    val duration = getColumnIndex("duration_millis")
    while (videos.size < MAX_PREVIEWS && moveToNext()) {
        if (getString(owner) != YOUTUBE_TV_PACKAGE) continue
        val title = getString(name)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val id = listingVideoId(getString(link)) ?: continue
        val channel = if (author >= 0) getString(author)?.trim()?.takeIf { it.isNotEmpty() } else null
        val length = if (duration >= 0) getLong(duration).takeIf { it > 0L } else null
        val video = YouTubeVideo(id, ChannelId(""), channel, title, 0L, length)
        val prior = videos[id]
        if (prior == null || (prior.durationMs == null && length != null)) videos[id] = video
    }
    return videos.values.toList()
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
