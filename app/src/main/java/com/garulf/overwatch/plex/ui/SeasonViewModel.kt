package com.garulf.overwatch.plex.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.plex.CONTINUE_MAX_AGE_MS
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.play.ACTIVE_LINK_FORM
import com.garulf.overwatch.plex.play.LinkCapabilities
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.defaultKey
import com.garulf.overwatch.plex.play.playButtonModel
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SeasonUiState(
    val season: PlexItem?,
    val episodes: List<PlexItem>?,
    val nextUp: PlexItem?,
    val model: PlayButtonModel?,
    val message: String?,
    val notFound: Boolean = false,
    val clearLogo: String? = null,
)

/** The episode to offer on a season page: one being watched in this season, else the same rules as the show page. */
fun seasonNextUp(seasonKey: String, continuing: List<PlexItem>, episodes: List<PlexItem>): PlexItem? =
    nextUp(seasonKey, continuing.firstOrNull { it.parentRatingKey == seasonKey }, emptyList(), episodes)

@OptIn(ExperimentalCoroutinesApi::class)
class SeasonViewModel(
    private val seasonKey: String,
    private val profile: ProfileId,
    private val library: PlexLibrary,
    defaults: PlayDefaultStore,
    private val handoff: PlexHandoff,
    private val caps: LinkCapabilities = ACTIVE_LINK_FORM.caps,
) : ViewModel() {
    private val actions = PlaybackActions(library, defaults, handoff, profile)
    private val message = TransientMessage(viewModelScope)
    private val notFound = MutableStateFlow(false)
    private val loadFailed = MutableStateFlow(false)
    private val episodesFailed = MutableStateFlow(false)
    private val clearLogo = MutableStateFlow<String?>(null)
    private var logoLoaded = false

    private val season: Flow<PlexItem?> = library.item(seasonKey, profile)
    private val episodes: Flow<List<PlexItem>?> = library.children(seasonKey, profile)

    private val nextUp: Flow<PlexItem?> =
        combine(library.continueWatching(profile), episodes) { continuing, episodes ->
            seasonNextUp(seasonKey, continuing, episodes.orEmpty())
        }

    private val model: Flow<PlayButtonModel?> =
        combine(nextUp, notFound) { next, gone -> next.takeUnless { gone } }
            .flatMapLatest { next ->
                if (next == null) {
                    flowOf(null)
                } else {
                    combine(defaults.observe(profile.value, defaultKey(next)), handoff.builtIn) { stored, builtIn ->
                        playButtonModel(next, null, stored, caps, episodeSuffix(next), builtIn)
                    }
                }
            }

    private val shownMessage: Flow<String?> =
        combine(
            combine(season, episodes, ::Pair),
            notFound,
            loadFailed,
            episodesFailed,
            message.text,
        ) { (season, episodes), gone, failed, unloaded, transient ->
            when {
                gone -> TITLE_GONE_MESSAGE
                failed && season == null -> PLEX_UNREACHABLE_MESSAGE
                unloaded && episodes == null -> PLEX_UNREACHABLE_MESSAGE
                else -> transient
            }
        }

    val state: StateFlow<SeasonUiState> = combine(
        combine(season, episodes, ::Pair),
        nextUp,
        model,
        shownMessage,
        combine(notFound, clearLogo, ::Pair),
    ) { (season, episodes), next, model, shown, (gone, logo) ->
        SeasonUiState(season, episodes, next, model, shown, gone, logo)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
        SeasonUiState(null, null, null, null, null),
    )

    private var skipNextResume = true
    private var refreshJob: Job? = null

    init {
        refresh(CHILDREN_OPEN_MAX_AGE_MS)
    }

    fun onResume() {
        if (skipNextResume) skipNextResume = false else refresh()
    }

    fun refresh(maxAgeMs: Long = 0) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            handoff.awaitPlaybackSync()
            coroutineScope {
                launch { refreshSeason() }
                launch { library.refreshContinue(profile, minOf(maxAgeMs, CONTINUE_MAX_AGE_MS)) }
                launch {
                    library.refreshChildren(seasonKey, profile, maxAgeMs)
                    episodesFailed.value = episodes.first() == null
                }
            }
        }
    }

    private suspend fun refreshSeason() {
        when (val result = library.refreshItem(seasonKey, profile)) {
            is ItemRefresh.Ok -> {
                notFound.value = false
                loadFailed.value = false
                result.detail.item.parentRatingKey?.let(::loadShowLogo)
            }
            ItemRefresh.NotFound -> notFound.value = true
            ItemRefresh.Failed -> loadFailed.value = true
        }
    }

    private fun loadShowLogo(showKey: String) {
        if (logoLoaded) return
        logoLoaded = true
        viewModelScope.launch {
            val show = library.refreshItem(showKey, profile) as? ItemRefresh.Ok ?: return@launch
            clearLogo.value = show.detail.clearLogo
        }
    }

    fun play() {
        val option = state.value.model?.default ?: return
        val episode = state.value.nextUp ?: return
        viewModelScope.launch { actions.play(episode, option)?.let(message::show) }
    }

    fun pick(option: PlayOption) {
        val episode = state.value.nextUp ?: return
        viewModelScope.launch { actions.pick(episode, option)?.let(message::show) }
    }

    fun runAction(action: PlayAction) {
        val episode = state.value.nextUp ?: return
        viewModelScope.launch {
            val failure = actions.runAction(episode, action)
            if (failure == null) refresh() else message.show(failure)
        }
    }

    class Factory(private val create: () -> SeasonViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
