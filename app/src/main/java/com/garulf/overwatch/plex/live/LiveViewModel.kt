package com.garulf.overwatch.plex.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val GUIDE_SPAN_MS = 12 * 60 * 60 * 1000L
internal const val HALF_HOUR_MS = 30 * 60 * 1000L
private const val SETTLE_MS = 150L
private const val RETRY_MS = 5_000L
private const val ATTEMPTS = 2

internal sealed interface LiveView {
    data object Guide : LiveView
    data object OnNow : LiveView
    data object Favorites : LiveView
    data class InCategory(val category: LiveCategory) : LiveView
}

/** [channels] is null until they have loaded. [schedule] holds programmes by channel id, and nothing for a channel that is still loading. */
internal data class LiveUiState(
    val view: LiveView = LiveView.Guide,
    val channels: List<LiveChannel>? = null,
    val schedule: Map<String, List<Programme>> = emptyMap(),
    val categories: List<LiveCategory> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val failure: String? = null,
) {
    fun nowOn(channel: LiveChannel, nowMs: Long): Programme? = schedule[channel.id]?.firstOrNull { it.isOn(nowMs) }

    fun nextOn(channel: LiveChannel, nowMs: Long): Programme? = schedule[channel.id]?.firstOrNull { it.startMs > nowMs }
}

internal fun guideStart(nowMs: Long): Long = nowMs - nowMs % HALF_HOUR_MS

internal class LiveViewModel(
    private val guide: LiveGuide,
    private val favorites: LiveFavorites,
    private val allowed: StateFlow<Boolean>,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val ui = MutableStateFlow(LiveUiState(favorites = favorites.ids.value))
    val state: StateFlow<LiveUiState> = ui.asStateFlow()
    private var loading: Job? = null

    init {
        viewModelScope.launch {
            favorites.ids.collect { ids ->
                ui.update { it.copy(favorites = ids) }
                if (ui.value.view == LiveView.Favorites) load()
            }
        }
        viewModelScope.launch {
            allowed.collect { yes ->
                if (yes) load() else {
                    loading?.cancel()
                    ui.value = LiveUiState(favorites = favorites.ids.value)
                }
            }
        }
    }

    /** Called whenever the page comes back. What is still fresh is not asked for again. */
    fun onOpen() = load()

    fun show(view: LiveView) {
        if (view == ui.value.view) return
        ui.update { it.copy(view = view, channels = null, failure = null) }
        load()
    }

    fun toggleFavorite(channel: LiveChannel) = favorites.toggle(channel.id)

    private fun load() {
        loading?.cancel()
        if (!allowed.value) return
        val view = ui.value.view
        loading = viewModelScope.launch {
            val lineup = guide.channels((view as? LiveView.InCategory)?.category)
            val shown = if (view == LiveView.Favorites) lineup.value.filter { it.id in favorites.ids.value } else lineup.value
            ui.update { it.copy(channels = shown, failure = lineup.problem) }
            val categories = guide.categories()
            ui.update { it.copy(categories = categories.value) }
            val together = shown.filter { it.origin.together }
            if (together.isEmpty()) return@launch
            val schedule = programmes(together)
            keep(together, schedule.value)
            ui.update { it.copy(failure = it.failure ?: schedule.problem) }
        }
    }

    /**
     * Loads what is on [channel], for as long as it is on the screen. A channel that is only passed by is never asked
     * for, because a list can have hundreds of them.
     */
    suspend fun fill(channel: LiveChannel) {
        if (channel.origin.together || !allowed.value) return
        delay(SETTLE_MS)
        repeat(ATTEMPTS) { attempt ->
            val found = programmes(listOf(channel)).value
            if (channel.id in found) return keep(listOf(channel), found)
            if (attempt < ATTEMPTS - 1) delay(RETRY_MS)
        }
        keep(listOf(channel), emptyMap())
    }

    private suspend fun programmes(channels: List<LiveChannel>): Loaded<Map<String, List<Programme>>> {
        val from = guideStart(clock())
        return guide.programmes(channels, from, from + GUIDE_SPAN_MS)
    }

    /** A channel without an answer keeps what it had. */
    private fun keep(channels: List<LiveChannel>, found: Map<String, List<Programme>>) = ui.update { state ->
        state.copy(schedule = state.schedule + channels.associate { it.id to (found[it.id] ?: state.schedule[it.id].orEmpty()) })
    }

    class Factory(private val create: () -> LiveViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
