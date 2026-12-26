package com.garulf.overwatch.plex.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.plex.CONTINUE_MAX_AGE_MS
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val CHILDREN_OPEN_MAX_AGE_MS = 15 * 60_000L

data class ShowUiState(
    val show: PlexItem?,
    val seasons: List<PlexItem>?,
    val currentSeason: String?,
    val nextUp: PlexItem?,
    val model: PlayButtonModel?,
    val message: String?,
    val notFound: Boolean = false,
    val clearLogo: String? = null,
    val rich: PlexRichDetail? = null,
    val sections: List<DetailsSection> = emptyList(),
    val shuffling: Boolean = false,
    val refreshing: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ShowViewModel(
    private val showKey: String,
    private val profile: ProfileId,
    private val library: PlexLibrary,
    defaults: PlayDefaultStore,
    private val handoff: PlexHandoff,
    private val caps: LinkCapabilities = ACTIVE_LINK_FORM.caps,
) : ViewModel() {
    private val actions = PlaybackActions(library, defaults, handoff, profile)
    private val message = TransientMessage(viewModelScope)
    private val onDeck = MutableStateFlow<PlexItem?>(null)
    private val notFound = MutableStateFlow(false)
    private val clearLogo = MutableStateFlow<String?>(null)
    private val loadFailed = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(true)
    private val shuffling = MutableStateFlow(false)
    private val rich = MutableStateFlow(library.cachedRich(showKey, profile))
    private val related = MutableStateFlow<List<RelatedRow>>(emptyList())
    private var relatedLoaded = false

    private val show: Flow<PlexItem?> = library.item(showKey, profile)
    private val seasons: Flow<List<PlexItem>?> = library.children(showKey, profile)

    private val fallbackEpisodes: Flow<List<PlexItem>> =
        seasons.map { it?.let(::fallbackSeason)?.ratingKey }.distinctUntilChanged().flatMapLatest { key ->
            if (key == null) flowOf(emptyList()) else library.children(key, profile).map { it.orEmpty() }
        }

    private val nextUp: Flow<PlexItem?> =
        combine(onDeck, library.continueWatching(profile), fallbackEpisodes) { deck, continuing, episodes ->
            nextUp(showKey, deck, continuing, episodes)
        }

    private val playbackSeason: Flow<String?> = combine(seasons, nextUp) { seasons, next ->
        next?.parentRatingKey?.takeIf { key -> seasons.orEmpty().any { it.ratingKey == key } }
            ?: fallbackSeason(seasons.orEmpty())?.ratingKey
    }.distinctUntilChanged()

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
        combine(show, notFound, loadFailed, message.text) { show, gone, failed, transient ->
            when {
                gone -> TITLE_GONE_MESSAGE
                failed && show == null -> PLEX_UNREACHABLE_MESSAGE
                else -> transient
            }
        }

    val state: StateFlow<ShowUiState> = combine(
        combine(show, seasons, playbackSeason, shuffling, refreshing, ::Browse),
        nextUp,
        model,
        shownMessage,
        combine(notFound, clearLogo, rich, related, ::Extras),
    ) { browse, next, model, shown, extras ->
        ShowUiState(
            browse.show, browse.seasons, browse.current, next, model, shown, extras.gone, extras.logo,
            rich = extras.rich,
            sections = showSections(extras.rich, extras.related),
            shuffling = browse.shuffling,
            refreshing = browse.refreshing,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
        ShowUiState(null, null, null, null, null, null),
    )

    private class Browse(
        val show: PlexItem?,
        val seasons: List<PlexItem>?,
        val current: String?,
        val shuffling: Boolean,
        val refreshing: Boolean,
    )

    private class Extras(val gone: Boolean, val logo: String?, val rich: PlexRichDetail?, val related: List<RelatedRow>)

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
        refreshing.value = true
        refreshJob = viewModelScope.launch {
            handoff.awaitPlaybackSync()
            coroutineScope {
                launch { refreshShow() }
                launch { library.refreshContinue(profile, minOf(maxAgeMs, CONTINUE_MAX_AGE_MS)) }
                launch { library.refreshChildren(showKey, profile, maxAgeMs) }
            }
            playbackSeason.first()?.let { season -> library.refreshChildren(season, profile, maxAgeMs) }
            refreshing.value = false
        }
    }

    private suspend fun refreshShow() {
        when (val result = library.refreshItem(showKey, profile, includeOnDeck = true)) {
            is ItemRefresh.Ok -> {
                onDeck.value = result.detail.onDeck
                clearLogo.value = result.detail.clearLogo
                result.detail.rich?.let { rich.value = it }
                loadRelated()
                notFound.value = false
                loadFailed.value = false
            }
            ItemRefresh.NotFound -> notFound.value = true
            ItemRefresh.Failed -> loadFailed.value = true
        }
    }

    private fun loadRelated() {
        if (relatedLoaded) return
        relatedLoaded = true
        viewModelScope.launch { related.value = library.related(showKey, profile) }
    }

    /** Plays every episode of the show in random order, specials left out unless there is nothing else. */
    fun shuffle() {
        val show = state.value.show ?: return
        if (shuffling.value) return
        shuffling.value = true
        viewModelScope.launch {
            try {
                actions.shuffle(show, allEpisodes())?.let(message::show)
            } finally {
                shuffling.value = false
            }
        }
    }

    /** Null when no season's episode list could be loaded. */
    private suspend fun allEpisodes(): List<PlexItem>? = coroutineScope {
        val known = seasons.first()
        if (known == null) library.refreshChildren(showKey, profile, CHILDREN_OPEN_MAX_AGE_MS)
        val all = known ?: seasons.first() ?: return@coroutineScope null
        val lists = shuffleSeasons(all)
            .map { season ->
                async {
                    library.refreshChildren(season.ratingKey, profile, CHILDREN_OPEN_MAX_AGE_MS)
                    library.children(season.ratingKey, profile).first()
                }
            }
            .awaitAll()
        if (lists.isNotEmpty() && lists.all { it == null }) return@coroutineScope null
        lists.flatMap { it.orEmpty() }.filter { it.kind == PlexKind.EPISODE }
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

    class Factory(private val create: () -> ShowViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
