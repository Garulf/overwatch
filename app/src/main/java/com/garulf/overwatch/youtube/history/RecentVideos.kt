package com.garulf.overwatch.youtube.history

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.VIDEO_LAUNCH_WINDOW_MS
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.parseChannelId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val MAX_RECENT = 10
private const val CLOCK_SKEW_MS = 5 * 60_000L
private val videoId = Regex("[A-Za-z0-9_-]{11}")

@Serializable
data class RecentVideo(
    val id: String,
    val title: String,
    val at: Long,
    val channel: String = "",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
) {
    init {
        require(videoId.matches(id))
        require(channel.isEmpty() || parseChannelId(channel)?.value == channel)
        require(durationMs in 0..MAX_PLAYBACK_MS && positionMs in 0..durationMs)
        SavedTitle(title, at)
    }

    val video get() = YouTubeVideo(id, ChannelId(channel), null, title, 0L, durationMs.takeIf { it > 0 })
    val canResume get() = canResumeVideo(positionMs, durationMs)

    internal companion object {
        fun from(video: YouTubeVideo, at: Long, positionMs: Long = 0, durationMs: Long = 0): RecentVideo? {
            if (!videoId.matches(video.videoId) || at !in 1..253402300799999L) return null
            val title = SavedTitle.from("youtube/${video.videoId}", video.title, at).title
            return RecentVideo(video.videoId, title, at, parseChannelId(video.channelId.value)?.value.orEmpty(), positionMs, durationMs)
        }
    }
}

internal fun decodeRecentVideos(raw: String): List<RecentVideo> {
    require(raw.length <= 16_384)
    val videos = Json.decodeFromString<List<RecentVideo>>(raw)
    require(videos.size <= MAX_RECENT && videos.distinctBy { it.id }.size == videos.size)
    return videos
}

private fun List<RecentVideo>.recent(now: Long) = filter { now - it.at in -CLOCK_SKEW_MS..VIDEO_LAUNCH_WINDOW_MS }
    .sortedWith(compareByDescending<RecentVideo> { it.at }.thenByDescending { it.durationMs }.thenBy { it.id })
    .distinctBy { it.id }.take(MAX_RECENT)

@Serializable
private data class VideoCache(
    val launches: List<RecentVideo> = emptyList(),
    val received: Map<String, List<RecentVideo>> = emptyMap(),
    val clearedAt: Long = 0,
)

internal class RecentVideoStore(
    private val data: DataStore<Preferences>,
    private val history: YouTubeHistory,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private fun key(profile: ProfileId) = stringPreferencesKey("recentYoutube:${profile.value}")

    private fun Preferences.read(profile: ProfileId): VideoCache =
        this[key(profile)]?.let { Json.decodeFromString<VideoCache>(it) } ?: VideoCache()

    private suspend fun update(profile: ProfileId, change: (VideoCache) -> VideoCache) {
        data.edit { it[key(profile)] = Json.encodeToString(change(it.read(profile))) }
    }

    suspend fun launched(profile: ProfileId, video: YouTubeVideo, at: Long) {
        val item = RecentVideo.from(video, at) ?: return
        update(profile) { it.copy(launches = (listOf(item) + it.launches).recent(now())) }
    }

    // A TV publishes only its own activity. Replacing its snapshot also withdraws cleared titles.
    suspend fun snapshot(profile: ProfileId): List<RecentVideo> {
        val cache = data.data.first().read(profile)
        val local = history.current(profile)
        val watched = local.entries.takeIf { local.enabled }.orEmpty().take(MAX_RECENT).mapNotNull {
            RecentVideo.from(it.video, it.watchedAt, it.positionMs, it.durationMs)
        }
        return (watched + cache.launches).recent(now())
    }

    suspend fun receive(profile: ProfileId, sources: Map<String, List<RecentVideo>>) {
        val clock = now()
        update(profile) { cache ->
            val received = (cache.received + sources).mapValues { (_, videos) ->
                videos.filter { it.at > cache.clearedAt }.recent(clock)
            }.filterValues { it.isNotEmpty() }
            cache.copy(received = received)
        }
    }

    fun observe(profile: ProfileId): Flow<List<RecentVideo>> = data.data.map {
        it.read(profile).received.values.flatten().recent(now())
    }.distinctUntilChanged().catch {
        if (it !is IOException && it !is IllegalArgumentException) throw it
        emit(emptyList())
    }

    suspend fun clear(profile: ProfileId) = update(profile) { VideoCache(clearedAt = now()) }

    suspend fun forget(profile: ProfileId) {
        data.edit { it.remove(key(profile)) }
    }
}
