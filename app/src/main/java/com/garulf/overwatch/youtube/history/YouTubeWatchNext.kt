package com.garulf.overwatch.youtube.history

import android.content.Context
import android.database.Cursor
import android.media.tv.TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.listingVideoId
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.youtube.youTubeRows
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile

private const val MAX_WATCH_NEXT = 100

internal class YouTubeWatchNext(
    private val preferences: DataStore<Preferences>,
    private val allowed: () -> Boolean,
    private val changes: Flow<Unit>,
    private val query: () -> Cursor?,
) {
    private fun key(profile: ProfileId) = booleanPreferencesKey("youtube_watch_next:${profile.value}")

    fun enabled(profile: ProfileId): Flow<Boolean> = preferences.data.map { it[key(profile)] == true }.catch {
        if (it !is IOException) throw it
        emit(false)
    }.distinctUntilChanged()

    suspend fun setEnabled(profile: ProfileId, enabled: Boolean) {
        preferences.edit {
            if (enabled) it[key(profile)] = true else it.remove(key(profile))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(profile: ProfileId): Flow<List<HistoryEntry>> = enabled(profile).flatMapLatest { on ->
        if (!on || !allowed()) return@flatMapLatest flowOf(emptyList<HistoryEntry>())
        changes.transformWhile {
            val entries = if (allowed()) read() else emptyList()
            val granted = allowed()
            emit(if (granted) entries else emptyList())
            granted
        }
    }.catch {
        if (it is CancellationException || it !is RuntimeException) throw it
        emit(emptyList())
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun read(): List<HistoryEntry> = try {
        query()?.use { it.readWatchNext() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: RuntimeException) {
        emptyList()
    }
}

internal fun Context.queryYouTubeWatchNext(): Cursor? = youTubeRows(
    "watch_next_program", "package_name", "watch_next_type", "intent_uri", "title", "author",
    "duration_millis", "last_playback_position_millis", "last_engagement_time_utc_millis",
)

private fun Cursor.readWatchNext(): List<HistoryEntry> {
    val owner = getColumnIndexOrThrow("package_name")
    val type = getColumnIndexOrThrow("watch_next_type")
    val link = getColumnIndexOrThrow("intent_uri")
    val title = getColumnIndexOrThrow("title")
    val author = getColumnIndex("author")
    val duration = getColumnIndexOrThrow("duration_millis")
    val position = getColumnIndexOrThrow("last_playback_position_millis")
    val engagement = getColumnIndexOrThrow("last_engagement_time_utc_millis")
    val newest = mutableMapOf<String, HistoryEntry>()
    while (moveToNext()) {
        if (getString(owner) != YOUTUBE_TV_PACKAGE || getString(type)?.toIntOrNull() != WATCH_NEXT_TYPE_CONTINUE) continue
        val id = listingVideoId(getString(link)) ?: continue
        val watchedAt = getString(engagement)?.toLongOrNull() ?: continue
        if (watchedAt <= (newest[id]?.watchedAt ?: 0L)) continue
        val positionMs = getString(position)?.toLongOrNull()?.takeIf { it > 0L } ?: continue
        val durationMs = getString(duration)?.toLongOrNull() ?: continue
        val name = getString(title)?.trim() ?: continue
        val channel = if (author < 0) null else getString(author)?.trim()?.takeIf { it.isNotEmpty() }
        val video = YouTubeVideo(id, ChannelId(""), channel, name, 0L, durationMs)
        val entry = HistoryEntry(video, positionMs, durationMs, watchedAt)
        if (!entry.valid()) continue
        newest[id] = entry
        if (newest.size > MAX_WATCH_NEXT) newest.remove(newest.minBy { it.value.watchedAt }.key)
    }
    return newest.values.sortedByDescending { it.watchedAt }
}
