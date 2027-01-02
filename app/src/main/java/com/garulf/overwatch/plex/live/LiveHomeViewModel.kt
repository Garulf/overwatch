package com.garulf.overwatch.plex.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

internal const val HOME_CHANNELS = 8
internal const val HOME_RELOAD_MS = 60 * 60 * 1000L
internal const val HOME_RETRY_MS = 5 * 60 * 1000L

/**
 * Favorites, then what was [watched] last. The start of the [lineup] stands in for someone who has neither, or whose
 * channels are all gone. A lineup that isn't [complete] can't tell whether they are.
 */
internal fun homeChannels(lineup: List<LiveChannel>, liked: Set<String>, watched: List<String>, complete: Boolean): List<LiveChannel> {
    val byId = lineup.associateBy { it.id }
    val own = (lineup.filter { it.id in liked } + watched.mapNotNull(byId::get)).distinct()
    val standIns = own.isEmpty() && (complete || (liked.isEmpty() && watched.isEmpty()))
    return (if (standIns) lineup else own).take(HOME_CHANNELS)
}

/** The few live channels Home shows. */
internal class LiveHomeViewModel(
    private val guide: LiveGuide,
    private val favorites: LiveFavorites,
    private val history: LiveHistory,
    private val allowed: StateFlow<Boolean>,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val ui = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = ui.asStateFlow()

    fun toggleFavorite(channel: LiveChannel) = favorites.toggle(channel.id)

    /** Loads the channels and keeps them up to date until it is cancelled. */
    suspend fun keepFresh() = combine(allowed, favorites.ids, history.ids, ::Triple).collectLatest { (yes, liked, watched) ->
        if (!yes) {
            ui.value = LiveUiState()
            return@collectLatest
        }
        ui.update { it.copy(favorites = liked) }
        while (true) {
            val complete = load(liked, watched)
            delay(if (complete) HOME_RELOAD_MS else HOME_RETRY_MS)
        }
    }

    /** Shows the channels once their programmes are known, so that no card changes its text. Returns whether all of it loaded. */
    private suspend fun load(liked: Set<String>, watched: List<String>): Boolean {
        val lineup = guide.channels()
        val complete = lineup.problem == null
        val known = lineup.value + ui.value.channels.orEmpty().filter { it.origin in lineup.failed }
        val chosen = homeChannels(known, liked, watched, complete)
        val from = guideStart(clock())
        val schedule = guide.programmes(chosen, from, from + GUIDE_SPAN_MS)
        ui.update { old ->
            old.copy(
                channels = chosen,
                schedule = chosen.associate { it.id to (schedule.value[it.id] ?: old.schedule[it.id].orEmpty()) },
            )
        }
        return complete && schedule.problem == null && chosen.all { it.id in schedule.value }
    }

    class Factory(private val create: () -> LiveHomeViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
