package com.garulf.overwatch.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.AppDiscoveryIssue
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.isNativeGame
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.LOADING_BAND
import com.garulf.overwatch.home.band.HomeBand
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.band.RowSource
import com.garulf.overwatch.home.band.SavedItem
import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.home.band.homeBand
import com.garulf.overwatch.home.band.recommendedCards
import com.garulf.overwatch.home.band.whatsNewCards
import com.garulf.overwatch.home.themes.ThemeOptions
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.plex.CONTINUE_MAX_AGE_MS
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.forDisplay
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.LibraryAccess
import com.garulf.overwatch.home.band.shortcutCards
import com.garulf.overwatch.home.band.extraCards
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.shelf.formatMediaStat
import com.garulf.overwatch.shelf.homeAppsRow
import com.garulf.overwatch.shelf.formatVideoStat
import com.garulf.overwatch.shelf.videoShelfEntries
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.history.RecentVideo
import com.garulf.overwatch.shelf.VIDEO_LAUNCH_WINDOW_MS
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.youtube.ui.YOUTUBE_OPEN_FAILED_MESSAGE
import com.garulf.overwatch.youtube.ui.withUploadChannel
import com.garulf.overwatch.shelf.mediaShelfEntries
import com.garulf.overwatch.shelf.mixShelf
import com.garulf.overwatch.shelf.buildRecentShelf
import com.garulf.overwatch.shelf.formatGameStat
import com.garulf.overwatch.shelf.formatLastOpened
import com.garulf.overwatch.shelf.gameShelfEntries
import com.garulf.overwatch.sync.media.ResumeCard
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.ZoneId
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val shelf: List<ShelfItem>?,
    val weather: WeatherState,
    val lowEffects: Boolean,
    val message: String?,
    val visibleApps: List<ShelfEntry> = emptyList(),
    val recentPortraits: Boolean = false,
    val recent: RecentPreferences = RecentPreferences(),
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

/** How often the band re-reads the clock, so day labels and the 7-day and 3-day windows roll over while Home stays open. */
internal const val BAND_TICK_MS = 5 * 60_000L

private fun periodicTick(periodMs: Long): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(periodMs)
    }
}

private fun Flow<List<LaunchStat>>.watchPlexLaunches(refresh: suspend (Long) -> Unit): Flow<List<LaunchStat>> = channelFlow {
    var previous: Map<String, LaunchStat>? = null
    var pending: Job? = null
    collect { stats ->
        send(stats)
        val before = previous
        val plex = stats.filter { it.itemKey.startsWith("plex:") || it.itemKey == "app:$PLEX_PACKAGE" }
            .associateBy { it.itemKey }
        previous = plex
        if (before == null) return@collect
        // Only launches on this TV increment the count.
        val remoteLaunch = plex.values.any { item ->
            val old = before[item.itemKey]
            item.lastLaunchedAt > (old?.lastLaunchedAt ?: 0L) && item.launchCount == (old?.launchCount ?: 0)
        }
        if (!remoteLaunch) return@collect
        pending?.cancel()
        pending = launch {
            delay(1_000)
            try {
                refresh(0)
                // Plex can publish the first progress update after the launch has already synced.
                delay(CONTINUE_MAX_AGE_MS)
                refresh(CONTINUE_MAX_AGE_MS)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "Continue Watching refresh failed (${e::class.java.simpleName})")
            }
        }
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
    recent: Flow<List<PlexItem>> = flowOf(emptyList()),
    unwatched: Flow<List<PlexItem>> = flowOf(emptyList()),
    private val refreshRecent: suspend (force: Boolean) -> Unit = {},
    bandTick: Flow<Unit> = periodicTick(BAND_TICK_MS),
    private val recommendations: Flow<YouTubeRecommendations> = flowOf(YouTubeRecommendations()),
    private val history: StateFlow<HistoryState> = MutableStateFlow(HistoryState()),
    pairedVideos: Flow<List<RecentVideo>> = flowOf(emptyList()),
    private val resumeVideo: suspend (YouTubeVideo, Long) -> VideoLaunch = { video, _ -> playVideo(video) },
    recentPortraits: Flow<Boolean> = flowOf(false),
    homeRows: Flow<HomeRows> = flowOf(HomeRows()),
    preferences: Flow<RecentPreferences> = flowOf(RecentPreferences()),
    private val removeRecent: suspend (ShelfItem) -> Unit = {},
    private val resumePlex: suspend (PlexItem) -> Boolean = { false },
    watchLater: Flow<List<BandCard>> = flowOf(emptyList()),
    private val canOpenSaved: suspend (SavedItem) -> Boolean = { false },
    movies: Flow<List<PlexItem>?> = flowOf(null),
    shows: Flow<List<PlexItem>?> = flowOf(null),
    libraryAccess: Flow<LibraryAccess> = flowOf(LibraryAccess()),
    private val openChannel: (String) -> Boolean = { false },
    val appDiscoveryIssue: StateFlow<AppDiscoveryIssue?> = MutableStateFlow(null),
    private val loadDetail: suspend (PlexItem) -> PlexDetail? = { null },
    private val themed: ThemedRows? = null,
    refreshContinue: suspend (maxAgeMs: Long) -> Unit = {},
) : ViewModel() {
    private val message = TransientMessage(viewModelScope)

    private class ShelfVideos(
        val uploads: List<YouTubeVideo>?,
        val previews: List<YouTubeVideo>,
        val history: HistoryState,
        val paired: List<RecentVideo>,
    )

    private class ShelfInputs(
        val apps: List<LaunchableApp>?,
        val stats: List<LaunchStat>,
        val prefs: List<AppPref>,
        val continueItems: List<PlexItem>,
        val games: List<GameEntry>?,
        val videos: ShelfVideos,
    )

    private class Shelf(val items: List<ShelfItem>, val visibleApps: List<ShelfEntry>, val recent: RecentPreferences)

    private fun buildShelf(inputs: ShelfInputs, prefs: RecentPreferences): Shelf? = inputs.apps?.let {
        val at = now()
        val visible = buildRecentShelf(it, inputs.stats, inputs.prefs, limit = Int.MAX_VALUE)
        val youtubeHidden = inputs.prefs.any { pref -> pref.packageName == YOUTUBE_TV_PACKAGE && pref.hidden }
        val videos = videoShelfEntries(
            inputs.videos.uploads.orEmpty(),
            inputs.stats,
            at,
            previews = if (youtubeHidden) emptyList() else inputs.videos.previews,
            history = if (youtubeHidden) HistoryState() else inputs.videos.history,
            paired = if (youtubeHidden) emptyList() else inputs.videos.paired,
            include = prefs::visible,
        )
        val items = mixShelf(
            visible.filter(prefs::visible),
            mediaShelfEntries(inputs.continueItems, inputs.stats, at).filter(prefs::visible) +
                gameShelfEntries(inputs.games.orEmpty(), inputs.stats, at, include = prefs::visible) +
                videos,
        )
        Shelf(items, visible, prefs)
    }

    private val sharedGames: Flow<List<GameEntry>?> = games.untilFirstOrTimeout()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), replay = 1)

    private val sharedVideos: Flow<List<YouTubeVideo>?> = videos.untilFirstOrTimeout()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), replay = 1)

    private var previewLoad: Job? = null
    private val previewRows = MutableStateFlow(YouTubeRecommendations())
    private val previews: Flow<List<YouTubeVideo>> = combine(previewRows, sharedVideos) { listings, uploads ->
        val rows = listings.videos
        if (rows.isEmpty() || uploads.isNullOrEmpty()) return@combine rows
        val byId = uploads.associateBy { it.videoId }
        rows.map { it.withUploadChannel(byId) }
    }

    private val paired = combine(pairedVideos, appPrefs) { videos, prefs ->
        if (prefs.any { it.packageName == YOUTUBE_TV_PACKAGE && it.hidden }) emptyList() else videos
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), emptyList())

    private val shelfVideos = combine(sharedVideos, previewRows.map { it.allVideos }, history, paired, ::ShelfVideos)

    private val shelf: Flow<Shelf?> =
        combine(
            apps,
            launchStats.watchPlexLaunches(refreshContinue),
            appPrefs,
            combine(continueWatching, homeRows.map { it.layout.hideSpoilers }.distinctUntilChanged()) { items, hide ->
                if (hide) items.map { it.forDisplay(true) } else items
            },
            combine(sharedGames, shelfVideos, ::Pair),
        ) { appList, stats, prefs, continueItems, (gameList, videoList) ->
            ShelfInputs(appList, stats, prefs, continueItems, gameList, videoList)
        }.combine(preferences) { inputs, prefs ->
            withContext(computeDispatcher) { buildShelf(inputs, prefs) }
        }

    /** The paired host's id, for reading cached host art. Reading it never contacts the PC. */
    val hostId: StateFlow<String?> = hostId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), null)

    val state: StateFlow<HomeUiState> =
        combine(shelf, weather, combine(lowEffects, recentPortraits, ::Pair), message.text) { recent, forecast, (effects, portraits), notice ->
            HomeUiState(recent?.items, forecast, effects, notice, recent?.visibleApps.orEmpty(), portraits, recent?.recent ?: RecentPreferences())
        }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
                HomeUiState(shelf = null, weather = weather.value, lowEffects = false, message = null),
            )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val band: StateFlow<HomeBand> = homeRows.flatMapLatest { rows ->
        fun <T> source(option: RowSource, items: Flow<List<T>>): Flow<List<T>> =
            if (rows.includes(option)) items else flowOf(emptyList())

        val whatsNew = combine(
            source(RowSource.NEW_PLEX, recent.catch { emit(emptyList()) }),
            source(RowSource.NEW_YOUTUBE, sharedVideos.map { it.orEmpty() }),
            bandTick,
        ) { recentItems, videoList, _ -> whatsNewCards(recentItems.map { it.forDisplay(rows.layout.hideSpoilers) }, videoList, now(), zone()) }
        val recommended = combine(
            source(RowSource.MOVIES, unwatched.catch { emit(emptyList()) }),
            source(RowSource.GAMES, sharedGames.map { it.orEmpty() }),
            source(RowSource.VIDEOS, previews),
            bandTick,
        ) { unwatchedItems, gameList, videos, _ -> recommendedCards(unwatchedItems, gameList, now(), zone(), videos) }
        val youtube = rows.includes(RowSource.SAVED_YOUTUBE)
        val plex = rows.includes(RowSource.SAVED_PLEX)
        val saved: Flow<List<BandCard>> = when {
            youtube && plex -> watchLater
            youtube -> watchLater.map { cards -> cards.filter { it.target is BandTarget.Play } }
            plex -> watchLater.map { cards -> cards.filter { it.target is BandTarget.Open } }
            else -> flowOf(emptyList())
        }
        val extras = rows.order.filter { it !in rows.hidden && it !in BandRowKind.standard }
        val pins = rows.layout.shortcuts.takeIf { BandRowKind.SHORTCUTS in extras }.orEmpty()
        val extraRows: Flow<Map<BandRowKind, List<BandCard>>> = if (extras.isEmpty()) flowOf(emptyMap()) else {
            val library = combine(
                if (BandRowKind.SAVED_VIEW in extras || BandRowKind.RELEASES in extras) movies else flowOf(null),
                if (pins.keys.any { it.startsWith("show/") }) shows else flowOf(null),
                if (BandRowKind.FINISH in extras) continueWatching else flowOf(emptyList()),
            ) { films, series, watching -> Triple(films.orEmpty(), series.orEmpty(), watching) }
            val visibleApps = combine(apps, appPrefs) { list, prefs ->
                buildRecentShelf(list.orEmpty(), emptyList(), prefs, Int.MAX_VALUE).map { it.app }
            }
            combine(libraryAccess, library, visibleApps, sharedGames, bandTick) { access, media, installed, available, _ ->
                val (films, series, watching) = media
                val gamesNow = available.orEmpty()
                val shortcuts = shortcutCards(pins, installed, gamesNow, series, access)
                val at = now()
                rows.extraCards(access, films, watching, gamesNow, shortcuts, at, Instant.ofEpochMilli(at).atZone(zone()).year)
            }
        }
        val themedRows = themed?.observe(ThemeOptions(rows.layout.themes, rows.layout.themedCollections), bandTick)
            ?.catch { emit(emptyList()) } ?: flowOf(emptyList())
        combine(whatsNew, recommended, saved, extraRows, themedRows) { news, picks, titles, extra, movies ->
            homeBand(news, picks, titles, rows, extra).withThemed(movies)
        }
    }.flowOn(computeDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS, replayExpirationMillis = 0), LOADING_BAND)

    private val includeUnpinned = homeRows.map { it.includes(RowSource.UNPINNED_APPS) }.distinctUntilChanged()

    /** Wait for the app list before displaying the "All apps" tile. */
    val appsRow: StateFlow<List<LaunchableApp>?> =
        combine(apps, launchStats, appPrefs, includeUnpinned) { appList, stats, prefs, unpinned ->
            appList?.let { homeAppsRow(it, stats, prefs, includeUnpinned = unpinned) }
        }
            .flowOn(computeDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), null)

    /** Android games open their page first, like Steam games; other apps launch. */
    fun openApp(app: LaunchableApp, onStarted: () -> Unit = {}) {
        if (app.isNativeGame()) openPage(Page.AndroidGame(app.packageName)) else launch(app, onStarted)
    }

    private var savedOpen: Job? = null

    internal fun cancelSavedOpen() {
        savedOpen?.cancel()
        savedOpen = null
    }

    fun open(card: BandCard) {
        cancelSavedOpen()
        cancelShuffle()
        val saved = card.saved ?: return open(card.target)
        savedOpen = viewModelScope.launch {
            val available = try {
                canOpenSaved(saved)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                false
            }
            ensureActive()
            if (available) open(card.target) else message.show("This title isn't available right now.")
        }
    }

    fun open(target: BandTarget, onStarted: () -> Unit = {}) {
        when (target) {
            is BandTarget.App -> openApp(target.app, onStarted)
            is BandTarget.Channel -> if (!openChannel(target.id)) message.show(YOUTUBE_OPEN_FAILED_MESSAGE) else onStarted()
            is BandTarget.Open -> openPage(target.page)
            is BandTarget.Play -> play(target.video, onStarted, recommendation = target.recommendation)
            is BandTarget.Shuffle -> shuffle(target.row, onStarted)
        }
    }

    /** Themed rows wait to change until nobody is in the rows below Recent. */
    fun browsingRows(active: Boolean) {
        themed?.browsing(active)
        if (!active) cancelShuffle()
    }

    private var shuffling: Job? = null

    internal fun cancelShuffle() {
        shuffling?.cancel()
        shuffling = null
    }

    private fun shuffle(row: ThemedRowId, onStarted: () -> Unit) {
        cancelShuffle()
        shuffling = viewModelScope.launch {
            message.show("Starting ${row.heading}…")
            if (themed?.shuffle(row) == true) onStarted() else message.replace("Couldn’t start shuffle. Try again.")
        }
    }

    internal fun open(item: ShelfItem, resumeHere: (ResumeCard) -> Unit = {}, onStarted: () -> Unit = {}) {
        when (item) {
            is ResumeShelfEntry -> resumeHere(item.card)
            is ShelfEntry -> openApp(item.app, onStarted)
            is MediaShelfEntry -> if (item.canResume && state.value.recent.resumePlex) {
                playPlex(item, onStarted)
            } else details(item)
            is GameShelfEntry -> openPage(Page.Game(item.entry.key))
            is VideoShelfEntry -> play(item.video, onStarted, item.source)
        }
    }

    internal fun details(entry: MediaShelfEntry) = details(entry.item)

    internal fun details(item: PlexItem) = openPage(pageFor(item))

    private val featuredDetails = HashMap<String, PlexDetail>()

    /** The logo, ratings and streams of a title Home features. The server is asked once per title. */
    internal suspend fun featuredDetail(item: PlexItem): PlexDetail? = featuredDetails[item.ratingKey]
        ?: try {
            loadDetail(item)?.also { featuredDetails[item.ratingKey] = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("HomeViewModel", "Details for a featured title failed (${e::class.java.simpleName})")
            null
        }

    private var resuming: Job? = null

    internal fun playPlex(entry: MediaShelfEntry, onStarted: () -> Unit) = playPlex(entry.item, onStarted)

    internal fun playPlex(item: PlexItem, onStarted: () -> Unit) {
        if (resuming?.isActive == true) return
        resuming = viewModelScope.launch {
            val started = try {
                resumePlex(item)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                false
            }
            if (started) onStarted() else {
                details(item)
                message.show("Couldn’t start playback. Choose a player from Details.")
            }
        }
    }

    internal fun dismiss(entry: ShelfItem) {
        viewModelScope.launch {
            try {
                removeRecent(entry)
            } catch (_: java.io.IOException) {
                message.show("Couldn’t remove this item from Recent.")
            }
        }
    }

    private fun play(
        video: YouTubeVideo,
        onStarted: () -> Unit,
        recentSource: VideoShelfEntry.Source? = null,
        recommendation: Boolean = false,
    ) {
        viewModelScope.launch {
            try {
                val saved = history.value.takeIf { it.enabled && recentSource != null }
                    ?.entries?.firstOrNull { it.video.videoId == video.videoId }
                val remote = paired.value.firstOrNull {
                    recentSource != null && it.id == video.videoId && now() - it.at <= VIDEO_LAUNCH_WINDOW_MS
                }
                if (recentSource == VideoShelfEntry.Source.PAIRED && remote == null) return@launch
                if (recentSource == VideoShelfEntry.Source.HISTORY && saved == null) return@launch
                if (recommendation && previewRows.value.videos.none { it.videoId == video.videoId }) return@launch
                if (recentSource == VideoShelfEntry.Source.PREVIEW && previewRows.value.allVideos.none { it.videoId == video.videoId }) return@launch
                val position = if (remote != null && remote.at > (saved?.watchedAt ?: 0L)) {
                    remote.positionMs.takeIf { remote.canResume }
                } else saved?.takeIf { it.canResume }?.positionMs
                val result = if (position != null) resumeVideo(video, position) else playVideo(video)
                when (result) {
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

    private fun launch(app: LaunchableApp, onStarted: () -> Unit) {
        viewModelScope.launch {
            when (launchApp(app)) {
                LaunchResult.Started -> onStarted()
                LaunchResult.NotFound -> message.show(APP_NOT_INSTALLED_MESSAGE)
            }
        }
    }

    internal fun showRecommendations() {
        hideRecommendations()
        previewLoad = viewModelScope.launch {
            recommendations.catch { error ->
                if (error is CancellationException || error !is Exception) throw error
                emit(YouTubeRecommendations())
            }.collect { listings ->
                ensureActive()
                previewRows.value = listings
            }
        }
    }

    internal fun hideRecommendations() {
        previewLoad?.cancel()
        previewLoad = null
        previewRows.value = YouTubeRecommendations()
    }

    fun retryApps() = refreshApps()

    fun onResume() {
        if (apps.value == null) refreshApps()
        viewModelScope.launch { refreshWeather() }
        val force = handoffStarted()
        viewModelScope.launch { refreshPlex(force) }
        viewModelScope.launch {
            try {
                refreshRecent(force)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("HomeViewModel", "Recent refresh failed (${e::class.java.simpleName})")
            }
        }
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
        is ResumeShelfEntry -> "${item.card.app} · ${item.card.detail}"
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
