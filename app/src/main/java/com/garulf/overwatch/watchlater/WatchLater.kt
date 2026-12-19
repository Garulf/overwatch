package com.garulf.overwatch.watchlater

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.home.band.BandArt
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.SavedItem
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart

internal data class WatchLaterState(
    val titles: Map<String, SavedTitle>,
    val libraryId: String?,
    val youtube: Boolean,
) {
    fun allows(key: String): Boolean = when {
        key.startsWith("youtube/") -> youtube
        else -> libraryId != null && key.substringAfter('/').substringBefore('/') == libraryId
    }
}

internal class WatchLater(
    private val profile: ProfileId,
    private val store: WatchLaterStore,
    private val plex: PlexLibrary,
    viewer: Flow<PlexViewer?>,
    prefs: Flow<List<AppPref>>,
) {
    val state = combine(store.observe(profile), viewer, plex.status(profile), prefs) { saved, current, status, apps ->
        fun hidden(pkg: String) = apps.any { it.packageName == pkg && it.hidden }
        val connected = status == PlexStatus.Ready || status == PlexStatus.Unreachable
        val libraryId = current?.takeIf { it.profile == profile && connected && !hidden(PLEX_PACKAGE) }?.libraryId()
        WatchLaterState(saved, libraryId, !hidden(YOUTUBE_TV_PACKAGE))
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun set(key: String, title: String?): Boolean {
        if (!state.first().allows(key)) return false
        store.set(profile, key, title)
        return true
    }

    suspend fun canOpen(item: SavedItem): Boolean {
        val before = state.first()
        if (!before.allows(item.key) || item.key !in before.titles) return false
        if (!item.needsLookup) return true
        val result = plex.refreshItem(item.key.substringAfterLast('/'), profile) as? ItemRefresh.Ok ?: return false
        val current = state.first()
        return item.key in current.titles && result.detail.item.watchKey(current.libraryId) == item.key
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val cards: Flow<List<BandCard>> = state.flatMapLatest { current ->
        val visible = current.titles.filterKeys(current::allows)
        fun library(kind: PlexKind): Flow<List<PlexItem>?> {
            if (visible.keys.none { it.startsWith("${kind.apiType}/") }) return flowOf(null)
            return plex.library(kind, profile).onStart { emit(null) }.catch { emit(null) }
        }
        combine(library(PlexKind.MOVIE), library(PlexKind.SHOW)) { movies, shows ->
            watchLaterCards(visible, movies, shows)
        }
    }.onStart { emit(emptyList()) }.flowOn(Dispatchers.Default)
}

internal fun watchLaterCards(
    visible: Map<String, SavedTitle>,
    movies: List<PlexItem>?,
    shows: List<PlexItem>?,
): List<BandCard> {
    val keys = visible.keys.mapTo(hashSetOf()) { it.substringAfterLast('/') }
    val byKey = (movies.orEmpty().asSequence() + shows.orEmpty()).filter { it.ratingKey in keys }.associateBy { it.ratingKey }
    return visible.entries.sortedWith(compareByDescending<Map.Entry<String, SavedTitle>> { it.value.savedAt }.thenBy { it.key })
        .map { (key, saved) ->
            val id = key.substringAfterLast('/')
            if (key.startsWith("youtube/")) {
                val video = YouTubeVideo(id, ChannelId(""), null, saved.title, 0L)
                BandCard(
                    key = key, title = saved.title, category = "YOUTUBE", subtitle = "Video", dateLabel = "",
                    art = BandArt.Video(id), summary = null, target = BandTarget.Play(video), saved = SavedItem(key),
                )
            } else {
                val show = key.startsWith("show/")
                val item = byKey[id]?.takeIf { it.kind.apiType == key.substringBefore('/') }
                val loaded = if (show) shows != null else movies != null
                BandCard(
                    key = key, title = item?.title ?: saved.title, category = if (show) "PLEX SHOW" else "PLEX MOVIE",
                    subtitle = when {
                        item != null -> item.year?.toString().orEmpty()
                        loaded -> "Unavailable · OK to retry"
                        else -> "Saved title"
                    },
                    dateLabel = "", art = BandArt.Plex(item?.let(::widePath)), summary = item?.summary,
                    target = BandTarget.Open(if (show) Page.Show(id) else Page.Details(id)),
                    saved = SavedItem(key, needsLookup = item == null),
                )
            }
        }
}
