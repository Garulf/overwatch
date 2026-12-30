package com.garulf.overwatch.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SONGS_AHEAD = 100

internal const val NO_PLAYERS = "Music Assistant has no players."

data class MusicUiState(
    val view: MusicView = MusicView.Shelf(MusicShelf.ALBUMS),
    val items: List<MusicItem>? = null,
    val loading: Boolean = true,
    val failure: String? = null,
    val players: List<MusicPlayer> = emptyList(),
    val player: String? = null,
    val openApp: Boolean = true,
    val choosingPlayer: Boolean = false,
)

internal class MusicViewModel(
    private val session: StateFlow<MusicSession?>,
    private val starter: MusicStarter,
    private val savePlayer: suspend (String) -> String?,
    private val saveOpenApp: suspend (Boolean) -> String?,
) : ViewModel() {
    private val ui = MutableStateFlow(MusicUiState())
    private val message = TransientMessage(viewModelScope)
    val state: StateFlow<MusicUiState> = ui.asStateFlow()
    val note: StateFlow<String?> = message.text

    private val seen = HashMap<MusicView, List<MusicItem>>()
    private val abouts = HashMap<String, String?>()
    private val behind = ArrayDeque<MusicView>()
    private var library: MusicLibrary? = null
    private var loading: Job? = null
    private var starting: Job? = null
    private var waiting: MusicPlay? = null

    init {
        viewModelScope.launch {
            session.collect { now ->
                ui.update { it.copy(player = now?.player, openApp = now?.openApp ?: true) }
                if (now?.library !== library) startOver(now?.library)
            }
        }
    }

    private fun startOver(next: MusicLibrary?) {
        library = next
        seen.clear()
        abouts.clear()
        behind.clear()
        starting?.cancel()
        waiting = null
        ui.update { MusicUiState(player = it.player, openApp = it.openApp) }
        if (next == null) return
        load()
        refreshPlayers()
    }

    fun onOpen() {
        if (library == null) return
        refreshPlayers()
        if (ui.value.failure != null) load()
    }

    fun show(view: MusicView) {
        behind.clear()
        switchTo(view)
    }

    fun open(item: MusicItem) {
        behind += ui.value.view
        switchTo(MusicView.Inside(item))
    }

    /** The view to go back to, or null at the top. */
    fun back(): MusicView? = behind.removeLastOrNull()?.also(::switchTo)

    private fun switchTo(view: MusicView) {
        ui.update { it.copy(view = view, items = seen[view], failure = null) }
        load()
    }

    private fun load() {
        val source = library ?: return
        val view = ui.value.view
        loading?.cancel()
        ui.update { it.copy(loading = true, failure = null) }
        loading = viewModelScope.launch {
            try {
                val known = seen[view]?.size ?: 0
                var latest = emptyList<MusicItem>()
                source.items(view).collect { items ->
                    latest = items
                    // Coming back to a long list must not shorten it while it loads again.
                    if (items.size >= known) ui.update { it.copy(items = items) }
                }
                seen[view] = latest
                ui.update { it.copy(items = latest, loading = false) }
            } catch (failure: MusicFailure) {
                ui.update { it.copy(loading = false, failure = failure.reason) }
            }
        }
    }

    private fun refreshPlayers() {
        val source = library ?: return
        viewModelScope.launch {
            try {
                val players = source.players()
                ui.update { it.copy(players = players) }
            } catch (_: MusicFailure) {
                // Starting music asks for the players again and says what is wrong.
            }
        }
    }

    suspend fun about(item: MusicItem): String? {
        if (item.uri in abouts) return abouts[item.uri]
        return try {
            library?.about(item).also { abouts[item.uri] = it }
        } catch (_: MusicFailure) {
            null
        }
    }

    /** Plays [item] the way its list suggests: with the rest of its album or playlist, or with the songs after it. */
    fun play(item: MusicItem) {
        val view = ui.value.view
        val songs = ui.value.items.orEmpty()
        start(
            when {
                view is MusicView.Inside -> MusicPlay(listOf(view.item.uri), start = item.uri)
                view is MusicView.Shelf && view.shelf == MusicShelf.SONGS ->
                    MusicPlay(songs.drop(songs.indexOf(item).coerceAtLeast(0)).take(SONGS_AHEAD).map { it.uri })
                else -> MusicPlay(listOf(item.uri))
            },
        )
    }

    fun playAll(shuffle: Boolean) {
        val view = ui.value.view as? MusicView.Inside ?: return
        start(MusicPlay(listOf(view.item.uri), shuffle = shuffle))
    }

    private fun start(play: MusicPlay) {
        val now = session.value ?: return
        waiting = null
        starting?.cancel()
        starting = viewModelScope.launch {
            try {
                val players = now.library.players()
                ui.update { it.copy(players = players) }
                val player = players.firstOrNull { it.id == now.player } ?: players.singleOrNull()
                when {
                    players.isEmpty() -> message.replace(NO_PLAYERS)
                    player == null -> {
                        waiting = play
                        ui.update { it.copy(choosingPlayer = true) }
                    }
                    else -> {
                        message.replace("Starting on ${player.name}…")
                        starter.start(now, player, play)
                        message.replace("Playing on ${player.name}")
                    }
                }
            } catch (failure: MusicFailure) {
                message.replace(failure.reason)
            }
        }
    }

    /** Remembers the player, and plays what was waiting for one. */
    fun choosePlayer(player: MusicPlayer) {
        val play = waiting
        waiting = null
        viewModelScope.launch {
            val problem = savePlayer(player.id)
            if (problem != null) message.replace(problem) else if (play != null) start(play)
        }
    }

    fun playerMenuShown() = ui.update { it.copy(choosingPlayer = false) }

    fun playerMenuClosed() {
        waiting = null
    }

    fun setOpenApp(on: Boolean) {
        viewModelScope.launch { saveOpenApp(on)?.let { message.replace(it) } }
    }

    class Factory(private val create: () -> MusicViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
