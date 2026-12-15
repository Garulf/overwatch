package com.garulf.overwatch.games.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.libraryGames
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.filterCounts
import com.garulf.overwatch.games.filterGames
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.targetApp
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.hostNoticeId
import com.garulf.overwatch.notify.wakeFailedEvent
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

const val GAMES_OPEN_MAX_AGE_MS = 15 * 60_000L
private const val TAG = "GamesViewModel"

data class GamesUiState(
    val games: List<LibraryGame>?,
    val filter: GameFilter,
    val counts: Map<GameFilter, Int>,
    val total: Int?,
    val steam: SteamStatus,
    val host: HostState,
    val hostName: String?,
    val canWake: Boolean,
    val message: String?,
    val hostId: String? = null,
    val hostAppTitles: Map<String, String> = emptyMap(),
)

private class Listing(
    val shown: List<LibraryGame>?,
    val filter: GameFilter,
    val counts: Map<GameFilter, Int>,
    val total: Int?,
    val titles: Map<String, String>,
)

private class HostInfo(val state: HostState, val name: String?, val canWake: Boolean, val id: String?)

class GamesViewModel(
    private val profile: ProfileId,
    private val library: GameLibrary,
    private val steam: SteamLibrary,
    private val host: GameHost,
    private val launcher: GameLauncher,
    pairedHostId: Flow<String?> = flowOf(null),
    workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val notices: NoticePoster = NoticePoster.None,
    installed: Flow<List<NativeGame>> = flowOf(emptyList()),
) : ViewModel() {
    private val filter = MutableStateFlow(GameFilter.ALL)
    private val message = TransientMessage(viewModelScope)
    private var wakeJob: Job? = null
    private var lookupJob: Job? = null

    private val catalog = combine(library.allGames(profile), installed, library.lists(profile)) { remote, native, lists ->
        val titles = remote.orEmpty().mapNotNull { entry ->
            if (entry.key in lists.hidden) null else entry.targetApp?.let { it.appId to it.title }
        }.toMap()
        Triple(libraryGames(remote, native), titles, lists)
    }

    private val listing: Flow<Listing> = combine(catalog, filter) { (all, titles, lists), selected ->
        val now = System.currentTimeMillis()
        val counts = all?.let { filterCounts(it, now, lists) }.orEmpty()
        val active = if (selected.optional && selected !in counts) GameFilter.ALL else selected
        if (active != selected) filter.compareAndSet(selected, active)
        Listing(
            shown = all?.let { filterGames(it, active, now, lists) },
            filter = active,
            counts = counts,
            total = counts[GameFilter.ALL],
            titles = titles,
        )
    }.flowOn(workDispatcher)

    private val hostInfo: Flow<HostInfo> = combine(host.state, host.canWake, host.config, pairedHostId) { state, canWake, config, paired ->
        HostInfo(
            state = state,
            name = config?.displayName()?.takeIf { it.isNotBlank() },
            canWake = canWake,
            id = paired ?: (state as? HostState.Awake)?.info?.uniqueId,
        )
    }

    val state: StateFlow<GamesUiState> = combine(listing, steam.status(profile), hostInfo, message.text) { listing, status, info, text ->
        GamesUiState(
            games = listing.shown,
            filter = listing.filter,
            counts = listing.counts,
            total = listing.total,
            steam = status,
            host = info.state,
            hostName = info.name,
            canWake = info.canWake,
            message = text,
            hostId = info.id,
            hostAppTitles = listing.titles,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
        GamesUiState(null, GameFilter.ALL, emptyMap(), null, SteamStatus.Loading, HostState.Checking, null, false, null),
    )

    fun setFilter(filter: GameFilter) {
        this.filter.value = filter
    }

    fun wakePc() {
        if (wakeJob?.isActive == true) return
        wakeJob = viewModelScope.launch {
            try {
                if (!launcher.wakeOnly()) {
                    message.show(wakeFailedMessage(hostName()))
                    notices.post(wakeFailedEvent(hostName(), hostNoticeId(host.config.value)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Wake failed: ${e.javaClass.simpleName}")
                message.show(LAUNCH_FAILED_MESSAGE)
            }
        }
    }

    fun onResume() {
        host.startPolling(this)
        viewModelScope.launch { guarded("Steam refresh") { steam.refresh(profile, GAMES_OPEN_MAX_AGE_MS) } }
        if (host.state.value is HostState.Awake) {
            lookupJob = viewModelScope.launch {
                guarded("host app refresh") { host.refreshApps() }
                guarded("host art lookup") { library.matchHostArt(profile) }
            }
        }
    }

    fun onPause() {
        lookupJob?.cancel()
        host.stopPolling(this)
    }

    override fun onCleared() {
        host.stopPolling(this)
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not run $what: ${e.javaClass.simpleName}")
        }
    }

    private fun hostName() = host.config.value?.displayName()?.takeIf { it.isNotBlank() } ?: NO_HOST_NAME

    class Factory(private val create: () -> GamesViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}

/** The note under the header. Unreachable only counts when saved games are showing, so an empty screen is not blamed twice. */
fun steamNote(status: SteamStatus, hasCache: Boolean): String? = when {
    status == SteamStatus.KeyRejected -> STEAM_KEY_REJECTED_MESSAGE
    status == SteamStatus.Private -> STEAM_PRIVATE_MESSAGE
    status == SteamStatus.Unreachable && hasCache -> "Couldn't reach Steam. Showing what was saved."
    else -> null
}

/** The signed-out state: chosen from the statuses, never from a null list alone, so loading never reads as signed out. */
fun showsSignedOut(games: List<LibraryGame>?, steam: SteamStatus, host: HostState): Boolean =
    games == null && steam == SteamStatus.NotSetUp && host != HostState.Checking && host != HostState.Waking && host !is HostState.Awake

/** The lines under the header: the Steam note (judged against the unfiltered total) and any transient message. */
fun headerNotes(steam: SteamStatus, total: Int?, message: String?): List<String> =
    listOfNotNull(steamNote(steam, hasCache = (total ?: 0) > 0), message)
