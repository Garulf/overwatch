package com.garulf.overwatch.games.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.ArtPin
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameButtonModel
import com.garulf.overwatch.games.play.GameContext
import com.garulf.overwatch.games.play.GameDefaultStore
import com.garulf.overwatch.games.play.GameLaunch
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.GameOption
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.games.play.STEAM_LINK_PACKAGE
import com.garulf.overwatch.games.play.gameButtonModel
import com.garulf.overwatch.games.play.pairHow
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.hostNoticeId
import com.garulf.overwatch.notify.wakeFailedEvent
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.stream.StreamClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val HOST_APP_PREFIX = "hostapp:"

const val GAME_GONE_MESSAGE = "This game is no longer in your library."
const val GAME_NOT_SET_UP_MESSAGE = "Set up Steam or your gaming PC in Settings to see this game."
const val LAUNCH_FAILED_MESSAGE = "Couldn't start that. Try again."
const val STEAM_KEY_REJECTED_MESSAGE = "Steam didn't accept the API key. Check it in Settings."
const val STEAM_PRIVATE_MESSAGE = "This Steam profile's game details are private."
const val NO_HOST_NAME = "your PC"
private const val TAG = "GameViewModel"

fun wakeFailedMessage(hostName: String) = "$hostName didn't wake. Check its power and Wake-on-LAN."

fun stopFailedMessage(title: String) = "Couldn't stop $title. Try again."

private enum class StopStep { IDLE, CONFIRMING, STOPPING }

data class GameUiState(
    val entry: GameEntry?,
    val model: GameButtonModel?,
    val host: HostState,
    val hostName: String,
    val hostId: String?,
    val waking: Boolean,
    val message: String?,
    val showProperties: Boolean,
    val lastLaunch: LaunchStat? = null,
    val runningTitle: String? = null,
    val store: SteamStoreInfo? = null,
    val tagNames: Map<Int, String> = emptyMap(),
    val sections: List<GameSection> = emptyList(),
    val confirmingStop: Boolean = false,
)

private data class StoreExtras(val info: SteamStoreInfo?, val tagNames: Map<Int, String>, val sections: List<GameSection>)

private val NO_EXTRAS = StoreExtras(null, emptyMap(), emptyList())

private sealed interface Lookup {
    data object Unavailable : Lookup
    data object Missing : Lookup
    data class Found(val entry: GameEntry) : Lookup
}

private data class Installed(val moonlight: Boolean, val steamLink: Boolean)

private data class Core(val lookup: Lookup, val context: GameContext, val hostId: String?)

/** What a page with no entry says. Null while the library is still loading, never from a missing entry alone. */
fun emptyPageMessage(steam: SteamStatus, host: HostState): String? = when {
    steam == SteamStatus.Loading || host == HostState.Checking || host == HostState.Waking -> null
    steam == SteamStatus.KeyRejected -> STEAM_KEY_REJECTED_MESSAGE
    steam == SteamStatus.Private -> STEAM_PRIVATE_MESSAGE
    steam == SteamStatus.NotSetUp && host !is HostState.Awake -> GAME_NOT_SET_UP_MESSAGE
    else -> null
}

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModel(
    private val key: String,
    private val profile: ProfileId,
    private val library: GameLibrary,
    private val host: GameHost,
    private val defaults: GameDefaultStore,
    private val launcher: GameLauncher,
    private val packages: PackageCheck,
    pairedHostId: Flow<String?> = flowOf(null),
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val notices: NoticePoster = NoticePoster.None,
    launchStats: Flow<List<LaunchStat>> = flowOf(emptyList()),
    menuOnly: Boolean = false,
) : ViewModel() {
    private val message = TransientMessage(viewModelScope)
    private val installed = MutableStateFlow(readInstalled())
    private val waking = MutableStateFlow(false)
    private val showProperties = MutableStateFlow(false)
    private val stopStep = MutableStateFlow(StopStep.IDLE)
    private var job: Job? = null
    private var lookupJob: Job? = null

    private val ownerLoaded: Flow<Boolean> =
        if (key.startsWith(HOST_APP_PREFIX)) host.apps.map { it != null } else library.steamStatus(profile).map { it == SteamStatus.Ready }

    private val lookup: Flow<Lookup> = combine(library.allGames(profile), ownerLoaded) { list, loaded ->
        when {
            list == null -> Lookup.Unavailable
            else -> list.firstOrNull { it.key == key }?.let(Lookup::Found) ?: if (loaded) Lookup.Missing else Lookup.Unavailable
        }
    }

    private val context: Flow<GameContext> = combine(host.state, host.canWake, host.config, installed, launcher.streamClient) { state, canWake, config, apps, client ->
        GameContext(
            hostName = config?.displayName()?.takeIf { it.isNotBlank() } ?: NO_HOST_NAME,
            hostConfigured = config != null,
            host = state,
            canWake = canWake,
            moonlightInstalled = apps.moonlight,
            steamLinkInstalled = apps.steamLink,
            streamInOverwatch = client == StreamClient.OVERWATCH,
        )
    }

    private val hostId: Flow<String?> = combine(pairedHostId, host.state) { paired, state ->
        paired ?: (state as? HostState.Awake)?.info?.uniqueId
    }

    private val core: Flow<Core> = combine(lookup, context, hostId, ::Core)

    private val stored: Flow<GameOption?> = defaults.observe(profile.value, key)

    private val lastLaunch = launchStats.map { stats -> stats.firstOrNull { it.itemKey == key } }.onStart { emit(null) }

    private val steamAppId = lookup.map { (it as? Lookup.Found)?.entry?.artAppId }.distinctUntilChanged()

    private val storeInfo: Flow<SteamStoreInfo?> =
        steamAppId.flatMapLatest { id ->
            if (id == null) return@flatMapLatest flowOf(null)
            channelFlow {
                launch { library.refreshStoreInfo(id) }
                library.storeInfo(id).collect { send(it) }
            }
        }

    private val extras: Flow<StoreExtras> =
        combine(library.games(profile), storeInfo, library.tagNames(), lookup) { games, info, names, found ->
            val entry = (found as? Lookup.Found)?.entry
            if (entry == null) return@combine NO_EXTRAS
            val store = info?.takeIf { it.appId == entry.artAppId }
            val all = games.orEmpty()
            val sections = if (store == null) emptyList() else {
                val owned = all.filter { it.steam != null && it.steam.appId != store.appId }
                gameSections(entry, store, owned, library.storeInfos(owned.mapNotNull { it.steam?.appId }))
            }
            StoreExtras(store, names, sections.ifEmpty { otherHostApps(entry, all) })
        }
            .flowOn(compute)
            .onStart { emit(NO_EXTRAS) }

    private val shownMessage: Flow<String?> =
        combine(lookup, library.steamStatus(profile), host.state, message.text) { found, steam, state, transient ->
            when (found) {
                Lookup.Missing -> GAME_GONE_MESSAGE
                Lookup.Unavailable -> emptyPageMessage(steam, state) ?: transient
                is Lookup.Found -> transient
            }
        }

    private val busy: Flow<Pair<Boolean, StopStep>> = combine(waking, stopStep, ::Pair)

    private val baseState: Flow<GameUiState> =
        combine(core, stored, busy, shownMessage, showProperties) { core, stored, (waking, stop), shown, properties ->
            val entry = (core.lookup as? Lookup.Found)?.entry
            GameUiState(
                entry = entry,
                model = entry?.let { gameButtonModel(it, core.context, stored, stopping = stop == StopStep.STOPPING) },
                host = core.context.host,
                hostName = core.context.hostName,
                hostId = core.hostId,
                waking = waking,
                message = shown,
                showProperties = properties,
                confirmingStop = stop == StopStep.CONFIRMING,
            )
        }

    val state: StateFlow<GameUiState> =
        combine(baseState, if (menuOnly) flowOf(NO_EXTRAS) else extras, lastLaunch, host.apps) { base, extra, launch, apps ->
            val current = (base.host as? HostState.Awake)?.info?.currentGame
            val matches = extra.info == null || extra.info.appId == base.entry?.artAppId
            base.copy(
                lastLaunch = launch,
                runningTitle = apps?.firstOrNull { it.appId == current }?.title,
                store = extra.info.takeIf { matches },
                tagNames = extra.tagNames,
                sections = if (matches) extra.sections else emptyList(),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
            GameUiState(null, null, HostState.Checking, NO_HOST_NAME, null, waking = false, message = null, showProperties = false),
        )

    internal suspend fun playWhenReady(): String? {
        val ready = state.first { it.model != null || it.message != null }
        val model = ready.model ?: return ready.message
        if (!model.ui.enabled) return model.how
        play()
        return awaitAction()
    }

    fun play() {
        val current = state.value
        val entry = current.entry ?: return
        val ui = current.model?.ui ?: return
        val option = ui.default?.takeIf { ui.enabled } ?: return
        startLaunch(entry, option)
    }

    /** A pick from the Play from modal saves the default and plays, except while the button is disabled: then it only saves. */
    fun pick(option: GameOption) {
        val current = state.value
        val entry = current.entry ?: return
        val enabled = current.model?.ui?.enabled == true
        viewModelScope.launch {
            saveDefault(option)
            if (enabled) startLaunch(entry, option)
        }
    }

    fun runAction(action: GameAction) {
        when (action) {
            GameAction.WAKE_PC -> runGuarded { wakePc() }
            GameAction.OPEN_MOONLIGHT -> runGuarded { if (!launcher.openMoonlight()) message.show(MOONLIGHT_MISSING) }
            GameAction.PROPERTIES -> showProperties.value = true
            GameAction.STREAM_VIA_MOONLIGHT_APP -> state.value.entry?.let { startLaunch(it, GameOption.MOONLIGHT, StreamClient.MOONLIGHT_APP) }
        }
    }

    /** The stop (X) button: Steam asks "Exit game?" before it ends anything. */
    fun askStop() {
        if (state.value.model?.ui?.stoppable == true) stopStep.value = StopStep.CONFIRMING
    }

    fun dismissStop() {
        stopStep.compareAndSet(StopStep.CONFIRMING, StopStep.IDLE)
    }

    fun confirmStop() {
        if (!stopStep.compareAndSet(StopStep.CONFIRMING, StopStep.IDLE)) return
        val title = state.value.entry?.title ?: return
        val failed = stopFailedMessage(title)
        runGuarded(failure = failed) {
            stopStep.value = StopStep.STOPPING
            try {
                if (!host.stopGame()) message.show(failed)
            } finally {
                stopStep.value = StopStep.IDLE
            }
        }
    }

    internal suspend fun awaitAction(): String? {
        job?.join()
        return message.text.value
    }

    fun cancelWake() {
        if (!waking.value) return
        job?.cancel()
        waking.value = false
    }

    fun closeProperties() {
        showProperties.value = false
    }

    fun onResume() {
        installed.value = readInstalled()
        host.startPolling(this)
        if (host.state.value is HostState.Awake) lookupJob = viewModelScope.launch { refreshHostApps() }
    }

    private suspend fun refreshHostApps() {
        try {
            host.refreshApps()
            library.matchHostArt(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not refresh the host apps: ${e.javaClass.simpleName}")
        }
    }

    fun pinSteamApp(pin: ArtPin) {
        val title = state.value.entry?.title ?: return
        viewModelScope.launch {
            try {
                library.pinSteamApp(title, pin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not save the Steam app id: ${e.javaClass.simpleName}")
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

    private fun readInstalled() = Installed(packages.installed(MOONLIGHT_PACKAGE), packages.installed(STEAM_LINK_PACKAGE))

    private suspend fun saveDefault(option: GameOption) {
        try {
            defaults.set(profile.value, key, option)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not save the default: ${e.javaClass.simpleName}")
        }
    }

    private fun startLaunch(entry: GameEntry, option: GameOption, client: StreamClient? = null) {
        runGuarded { show(launcher.launch(entry, option, profile, client, onWaking = { waking.value = true })) }
    }

    private suspend fun wakePc() {
        if (!launcher.wakeOnly()) return showWakeFailed()
        waking.value = true
        if (host.state.first { it != HostState.Waking } == HostState.Asleep) showWakeFailed()
    }

    private fun runGuarded(failure: String = LAUNCH_FAILED_MESSAGE, block: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Game action failed: ${e.javaClass.simpleName}")
                message.show(failure)
            } finally {
                waking.value = false
            }
        }
    }

    private fun show(result: GameLaunch) {
        val text = when (result) {
            GameLaunch.Started -> null
            GameLaunch.MoonlightMissing -> MOONLIGHT_MISSING
            GameLaunch.SteamLinkMissing -> "Steam Link isn't installed on this TV."
            GameLaunch.NoTarget -> noTargetText()
            GameLaunch.NoWakeAddress -> "Can't wake ${hostName()} yet. Pair it once while it's awake."
            GameLaunch.WakeFailed -> wakeFailedText()
            GameLaunch.StreamFailed -> "Couldn't open the stream."
        }
        text?.let(message::show)
        if (result == GameLaunch.WakeFailed) postWakeFailed()
    }

    private fun noTargetText(): String {
        val current = host.state.value
        return if (current is HostState.Awake && !current.paired) pairHow(hostName()) else "Install it on ${hostName()} to stream it here."
    }

    private fun showWakeFailed() {
        message.show(wakeFailedText())
        postWakeFailed()
    }

    private fun postWakeFailed() = notices.post(wakeFailedEvent(hostName(), hostNoticeId(host.config.value)))

    private fun wakeFailedText() = wakeFailedMessage(hostName())

    private fun hostName() = host.config.value?.displayName()?.takeIf { it.isNotBlank() } ?: NO_HOST_NAME

    class Factory(private val create: () -> GameViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }

    private companion object {
        const val MOONLIGHT_MISSING = "Moonlight isn't installed on this TV."
    }
}
