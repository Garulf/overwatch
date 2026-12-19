package com.garulf.overwatch.watchlater

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

private const val TITLE_LIMIT = 240
private val videoKey = Regex("youtube/[A-Za-z0-9_-]{11}")
private val plexKey = Regex("(movie|show)/[a-f0-9]{64}/[1-9][0-9]{0,18}")
private val unsafeTitle = Regex("://|//|x-plex-token|[?&](token|key|access_token)=", RegexOption.IGNORE_CASE)

internal fun validWatchKey(key: String): Boolean =
    videoKey.matches(key) || plexKey.matches(key) && key.substringAfterLast('/').toLongOrNull() != null

internal fun YouTubeVideo.watchKey(): String? = "youtube/$videoId".takeIf(videoKey::matches)

// Overwatch profile ids differ across TVs. Only the Plex server and viewer identify the same library.
internal fun PlexViewer.libraryId(): String =
    "$server\u0000$user\u0000$admin".encodeUtf8().sha256().hex()

internal fun PlexItem.watchKey(libraryId: String?): String? {
    if (libraryId == null || kind != PlexKind.MOVIE && kind != PlexKind.SHOW) return null
    return "${kind.apiType}/$libraryId/$ratingKey".takeIf(::validWatchKey)
}

@Serializable
internal data class SavedTitle(val title: String, val savedAt: Long) {
    init {
        require(savedAt in 1..253402300799999L)
        require(title.isNotBlank() && title.length <= TITLE_LIMIT && title.none(Char::isISOControl))
        require(!unsafeTitle.containsMatchIn(title))
    }

    companion object {
        fun from(key: String, title: String, now: Long): SavedTitle {
            val text = title.filterNot(Char::isISOControl).trim().take(TITLE_LIMIT).trimEnd { it.isHighSurrogate() }
            val fallback = if (key.startsWith("youtube/")) "YouTube video" else "Plex title"
            return SavedTitle(text.takeUnless { it.isBlank() || unsafeTitle.containsMatchIn(it) } ?: fallback, now)
        }
    }
}

internal class WatchLaterStore(private val data: DataStore<Preferences>) {
    private fun list(profile: ProfileId) = stringPreferencesKey("watchLater:${profile.value}")

    private fun Preferences.read(profile: ProfileId): Map<String, SavedTitle> {
        val raw = asMap()[list(profile)] ?: return emptyMap()
        return try {
            require(raw is String)
            val titles = Json.decodeFromString<Map<String, SavedTitle>>(raw)
            require(titles.keys.all(::validWatchKey))
            titles
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid Watch Later data", e)
        }
    }

    fun observe(profile: ProfileId): Flow<Map<String, SavedTitle>> =
        data.data.map { prefs ->
            try {
                prefs.read(profile)
            } catch (_: IOException) {
                emptyMap()
            }
        }.distinctUntilChanged().catch {
            if (it !is IOException) throw it
            emit(emptyMap())
        }

    suspend fun snapshot(profiles: List<ProfileId>): Map<String, Map<String, SavedTitle>> {
        if (profiles.isEmpty()) return emptyMap()
        val prefs = data.data.first()
        return profiles.associate { it.value to prefs.read(it) }
    }

    suspend fun set(profile: ProfileId, key: String, title: String?, now: Long = System.currentTimeMillis()) {
        require(validWatchKey(key))
        update(profile) { titles ->
            if (title == null) titles.remove(key)
            else titles.putIfAbsent(key, SavedTitle.from(key, title, now))
        }
    }

    suspend fun applySync(profile: ProfileId, before: Map<String, SavedTitle>, changes: Map<String, SavedTitle?>) {
        update(profile) { titles ->
            for ((key, saved) in changes) {
                require(validWatchKey(key))
                if (titles[key] != before[key]) continue
                if (saved == null) titles.remove(key) else titles[key] = saved
            }
        }
    }

    private suspend fun update(profile: ProfileId, edit: (MutableMap<String, SavedTitle>) -> Unit) {
        data.edit { prefs ->
            val titles = prefs.read(profile).toMutableMap()
            edit(titles)
            if (titles.isEmpty()) prefs.remove(list(profile)) else prefs[list(profile)] = Json.encodeToString(titles)
        }
    }

    suspend fun forget(profile: ProfileId) {
        data.edit { it.remove(list(profile)) }
    }
}
