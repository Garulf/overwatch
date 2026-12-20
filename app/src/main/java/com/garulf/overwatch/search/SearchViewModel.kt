package com.garulf.overwatch.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.ui.YOUTUBE_OPEN_FAILED_MESSAGE
import android.util.Log
import kotlinx.coroutines.CancellationException
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun searchEpisodes(library: PlexLibrary, profile: ProfileId): Flow<List<PlexItem>> = combine(
    library.continueWatching(profile),
    library.recent(profile),
    library.recentlyPlayed(PlexKind.SHOW, profile),
) { watching, added, played ->
    (watching + added + played.orEmpty()).filter { it.kind == PlexKind.EPISODE }.distinctBy { it.ratingKey }
}

private fun <T> Flow<List<T>?>.optional(): Flow<List<T>?> =
    catch { emit(null) }.onStart { emit(null) }

private fun Flow<List<PlexItem>?>.mediaIndex() =
    distinctUntilChanged().map { SearchIndex.media(it.orEmpty()) }

internal data class SearchPosition(
    val tab: SearchTab,
    val key: String,
    val firstVisibleIndex: Int,
    val scrollOffset: Int,
)

class SearchViewModel(
    apps: Flow<List<LaunchableApp>?>,
    movies: Flow<List<PlexItem>?>,
    shows: Flow<List<PlexItem>?>,
    games: Flow<List<GameEntry>?>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val openPage: (Page) -> Unit,
    rankDispatcher: CoroutineDispatcher = Dispatchers.Default,
    hostId: Flow<String?> = flowOf(null),
    videos: Flow<List<YouTubeVideo>?> = flowOf(emptyList()),
    private val playVideo: suspend (YouTubeVideo) -> VideoLaunch = { VideoLaunch.Started },
    episodes: Flow<List<PlexItem>?> = flowOf(emptyList()),
    appPrefs: Flow<List<AppPref>> = flowOf(emptyList()),
    launchStats: Flow<List<LaunchStat>> = flowOf(emptyList()),
) : ViewModel() {
    private val transientMessage = TransientMessage(viewModelScope)
    private val queryText = MutableStateFlow("")

    val query: StateFlow<String> = queryText
    internal var returnTo: SearchPosition? = null

    private val visibleApps = combine(apps, appPrefs) { installed, prefs ->
        val hidden = prefs.filter { it.hidden }.mapTo(hashSetOf()) { it.packageName }
        installed.orEmpty().filterNot { it.packageName in hidden }
    }

    private val index = combine(
        visibleApps.distinctUntilChanged().map { SearchIndex.apps(it) },
        movies.mediaIndex(),
        shows.mediaIndex(),
        episodes.optional().mediaIndex(),
        games.optional().distinctUntilChanged().map { SearchIndex.games(it.orEmpty()) },
        videos.optional().distinctUntilChanged().map { SearchIndex.videos(it.orEmpty()) },
    ) { sources -> SearchIndex.merge(*sources) }

    val results: StateFlow<List<SearchResult>> = combine(
        index,
        launchStats.optional().map { stats -> stats.orEmpty().associateBy { it.itemKey } },
        queryText,
    ) { index, stats, text -> index.search(text, stats) }
        .flowOn(rankDispatcher)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val message: StateFlow<String?> = transientMessage.text

    /** The paired host's id, for reading cached host art. Reading it never contacts the PC. */
    val hostId: StateFlow<String?> = hostId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), null)

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    internal suspend fun phoneSearch(text: String) = index.map { it.search(text).take(30) }
        .flowOn(Dispatchers.Default).debounce(200).first()

    fun setQuery(text: String) {
        returnTo = null
        queryText.value = text
    }

    fun launch(app: LaunchableApp) {
        viewModelScope.launch {
            if (launchApp(app) == LaunchResult.NotFound) transientMessage.show(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    fun open(media: SearchResult.Media) = openPage(pageFor(media.item))

    fun open(game: SearchResult.Game) = openPage(Page.Game(game.entry.key))

    fun play(result: SearchResult.Video) {
        viewModelScope.launch {
            try {
                if (playVideo(result.video) == VideoLaunch.NotInstalled) transientMessage.show(YOUTUBE_NOT_INSTALLED_MESSAGE)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("SearchViewModel", "Could not start a video (${e::class.java.simpleName})")
                transientMessage.show(YOUTUBE_OPEN_FAILED_MESSAGE)
            }
        }
    }

    class Factory(private val create: () -> SearchViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
