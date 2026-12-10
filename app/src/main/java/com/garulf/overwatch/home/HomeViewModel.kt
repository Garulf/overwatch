package com.garulf.overwatch.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.shelf.formatMediaStat
import com.garulf.overwatch.shelf.formatVideoStat
import com.garulf.overwatch.shelf.videoShelfEntries
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.ui.YOUTUBE_OPEN_FAILED_MESSAGE
import com.garulf.overwatch.shelf.mediaShelfEntries
import com.garulf.overwatch.shelf.mixShelf
import com.garulf.overwatch.shelf.buildRecentShelf
import com.garulf.overwatch.shelf.formatGameStat
import com.garulf.overwatch.shelf.formatLastOpened
import com.garulf.overwatch.shelf.gameShelfEntries
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.ZoneId
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val shelf: List<ShelfItem>?,
    val weather: WeatherState,
    val lowEffects: Boolean,
    val message: String?,
)

/** How long the shelf holds for the first games list and first uploads list, so a recent item is in the first shelf and selection does not shift. */
internal const val FIRST_EMISSION_WAIT_MS = 500L

private fun <T> Flow<T?>.untilFirstOrTimeout(): Flow<T?> = channelFlow {
    val fallback = launch {
        delay(FIRST_EMISSION_WAIT_MS)
        send(null)
    }
    catch { emit(null) }.collect {
        fallback.cancel()
        send(it)
    }
}

const val APP_NOT_INSTALLED_MESSAGE = "That app is no longer installed."

class HomeViewModel(
    private val apps: StateFlow<List<LaunchableApp>?>,
    launchStats: Flow<List<LaunchStat>>,
    appPrefs: Flow<List<AppPref>>,
    weather: StateFlow<WeatherState>,
    lowEffects: Flow<Boolean>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val refreshWeather: suspend () -> Unit,
    private val refreshApps: () -> Unit = {},
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    continueWatching: Flow<List<PlexItem>> = flowOf(emptyList()),
    private val refreshPlex: suspend (force: Boolean) -> Unit = {},
    private val handoffStarted: () -> Boolean = { false },
    private val openPage: (Page) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    games: Flow<List<GameEntry>?> = flowOf(emptyList()),
    private val refreshSteam: suspend (force: Boolean) -> Unit = {},
    private val gameStarted: () -> Boolean = { false },
    hostId: Flow<String?> = flowOf(null),
    videos: Flow<List<YouTubeVideo>?> = flowOf(emptyList()),
    private val refreshYouTube: suspend () -> Unit = {},
    private val playVideo: suspend (YouTubeVideo) -> VideoLaunch = { VideoLaunch.Started },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val message = TransientMessage(viewModelScope)

    private class ShelfInputs(
        val apps: List<LaunchableApp>?,
        val stats: List<LaunchStat>,
        val prefs: List<AppPref>,
        val continueItems: List<PlexItem>,
        val games: List<GameEntry>?,
        val videos: List<YouTubeVideo>?,
    )

    private fun buildShelf(inputs: ShelfInputs): List<ShelfItem>? = inputs.apps?.let {
        val at = now()
        mixShelf(
            buildRecentShelf(it, inputs.stats, inputs.prefs, limit = Int.MAX_VALUE),
            mediaShelfEntries(inputs.continueItems, inputs.stats, at) +
                gameShelfEntries(inputs.games.orEmpty(), inputs.stats, at) +
                videoShelfEntries(inputs.videos.orEmpty(), inputs.stats, at),
        )
    }

    private val shelf: Flow<List<ShelfItem>?> =
        combine(
            apps,
            launchStats,
            appPrefs,
            continueWatching,
            combine(games.untilFirstOrTimeout(), videos.untilFirstOrTimeout(), ::Pair),
        ) { appList, stats, prefs, continueItems, (gameList, videoList) ->
            ShelfInputs(appList, stats, prefs, continueItems, gameList, videoList)
        }.map { withContext(computeDispatcher) { buildShelf(it) } }

    /** The paired host's id, for reading cached host art. Reading it never contacts the PC. */
    val hostId: StateFlow<String?> = hostId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), null)

    val state: StateFlow<HomeUiState> =
        combine(shelf, weather, lowEffects, message.text, ::HomeUiState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
                HomeUiState(shelf = null, weather = weather.value, lowEffects = false, message = null),
            )

    fun open(item: ShelfItem, onStarted: () -> Unit = {}) {
        when (item) {
            is ShelfEntry -> launch(item, onStarted)
            is MediaShelfEntry -> openPage(Page.Details(item.item.ratingKey))
            is GameShelfEntry -> openPage(Page.Game(item.entry.key))
            is VideoShelfEntry -> play(item.video, onStarted)
        }
    }

    private fun play(video: YouTubeVideo, onStarted: () -> Unit) {
        viewModelScope.launch {
            try {
                when (playVideo(video)) {
                    VideoLaunch.Started -> onStarted()
                    VideoLaunch.NotInstalled -> message.show(YOUTUBE_NOT_INSTALLED_MESSAGE)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "Could not start a video (${e::class.java.simpleName})")
                message.show(YOUTUBE_OPEN_FAILED_MESSAGE)
            }
        }
    }

    private fun launch(entry: ShelfEntry, onStarted: () -> Unit) {
        viewModelScope.launch {
            when (launchApp(entry.app)) {
                LaunchResult.Started -> onStarted()
                LaunchResult.NotFound -> message.show(APP_NOT_INSTALLED_MESSAGE)
            }
        }
    }

    fun onResume() {
        if (apps.value == null) refreshApps()
        viewModelScope.launch { refreshWeather() }
        val force = handoffStarted()
        viewModelScope.launch { refreshPlex(force) }
        val steamForce = gameStarted()
        viewModelScope.launch {
            try {
                refreshSteam(steamForce)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "Steam refresh failed (${e::class.java.simpleName})")
            }
        }
        viewModelScope.launch {
            try {
                refreshYouTube()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "YouTube refresh failed (${e::class.java.simpleName})")
            }
        }
    }

    fun statLine(item: ShelfItem, now: Instant): String = when (item) {
        is ShelfEntry -> formatLastOpened(item.lastLaunchedAt?.let(Instant::ofEpochMilli), now, zone())
        is MediaShelfEntry -> formatMediaStat(item.item, item.tag)
        is GameShelfEntry -> formatGameStat(item.entry, item.lastUsedAt, now, zone())
        is VideoShelfEntry -> formatVideoStat(item, now, zone())
    }

    class Factory(private val create: () -> HomeViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
