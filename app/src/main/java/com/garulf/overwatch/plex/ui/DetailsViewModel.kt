package com.garulf.overwatch.plex.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexDetail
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val TITLE_GONE_MESSAGE = "This title is no longer on your Plex server."

data class DetailsUiState(
    val item: PlexItem?,
    val detail: PlexDetail?,
    val model: PlayButtonModel?,
    val notFound: Boolean,
    val message: String?,
    val rich: PlexRichDetail? = null,
    val sections: List<DetailsSection> = emptyList(),
)

private data class Rich(val detail: PlexRichDetail?, val sections: List<DetailsSection>)

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModel(
    private val ratingKey: String,
    private val profile: ProfileId,
    private val library: PlexLibrary,
    defaults: PlayDefaultStore,
    private val handoff: PlexHandoff,
    private val caps: LinkCapabilities = ACTIVE_LINK_FORM.caps,
) : ViewModel() {
    private val actions = PlaybackActions(library, defaults, handoff, profile)
    private val message = TransientMessage(viewModelScope)
    private val detail = MutableStateFlow<PlexDetail?>(null)
    private val notFound = MutableStateFlow(false)
    private val loadFailed = MutableStateFlow(false)

    private val item: Flow<PlexItem?> = library.item(ratingKey, profile)
    private val rich = MutableStateFlow(library.cachedRich(ratingKey, profile))
    private val showRich = MutableStateFlow<PlexRichDetail?>(null)
    private val related = MutableStateFlow<List<RelatedRow>>(emptyList())
    private val collection = MutableStateFlow<List<PlexItem>>(emptyList())
    private var lowerSectionsLoaded = false

    private val season: Flow<List<PlexItem>?> = item.map { current -> current?.takeIf { it.kind == PlexKind.EPISODE }?.parentRatingKey }
        .distinctUntilChanged()
        .flatMapLatest { key -> if (key == null) flowOf(null) else library.children(key, profile) }

    private val richState: Flow<Rich> = combine(item, rich, related, collection, combine(season, showRich, ::Pair)) {
            item, rich, related, collection, (season, show) ->
        val sections = when (item?.kind) {
            PlexKind.MOVIE -> movieSections(item, rich, related, collection)
            PlexKind.EPISODE -> episodeSections(item, rich, season, show)
            else -> emptyList()
        }
        Rich(rich, sections)
    }

    private val storedDefault: Flow<PlayOption?> = item.flatMapLatest {
        if (it == null) flowOf(null) else defaults.observe(profile.value, defaultKey(it))
    }

    private val model: Flow<PlayButtonModel?> =
        combine(item, detail, storedDefault, notFound, handoff.builtIn) { item, detail, stored, gone, builtIn ->
            item?.takeUnless { gone }?.let { playButtonModel(it, detail, stored, caps, builtIn = builtIn) }
        }

    private val shownMessage: Flow<String?> =
        combine(item, notFound, loadFailed, message.text) { item, gone, failed, transient ->
            when {
                gone -> TITLE_GONE_MESSAGE
                failed && item == null -> PLEX_UNREACHABLE_MESSAGE
                else -> transient
            }
        }

    val state: StateFlow<DetailsUiState> =
        combine(
            combine(item, detail, model, notFound, shownMessage) { item, detail, model, gone, shown ->
                DetailsUiState(item, detail, model, gone, shown)
            },
            richState,
        ) { base, extra -> base.copy(rich = extra.detail, sections = extra.sections) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
                DetailsUiState(item = null, detail = null, model = null, notFound = false, message = null),
            )

    private var skipNextResume = true
    private var refreshJob: Job? = null

    init {
        refresh()
    }

    fun onResume() {
        if (skipNextResume) skipNextResume = false else refresh(afterResume = true)
    }

    fun refresh(afterResume: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            handoff.awaitPlaybackSync()
            if (afterResume) launch { library.refreshContinue(profile, 0) }
            when (val result = library.refreshItem(ratingKey, profile)) {
                is ItemRefresh.Ok -> {
                    detail.value = result.detail
                    result.detail.rich?.let { rich.value = it }
                    notFound.value = false
                    loadFailed.value = false
                    loadLowerSections(result.detail.item, afterResume)
                }
                ItemRefresh.NotFound -> notFound.value = true
                ItemRefresh.Failed -> loadFailed.value = true
            }
        }
    }

    private fun loadLowerSections(item: PlexItem, afterResume: Boolean) {
        val refreshSeason = afterResume && item.kind == PlexKind.EPISODE
        if (lowerSectionsLoaded && !refreshSeason) return
        lowerSectionsLoaded = true
        viewModelScope.launch {
            when (item.kind) {
                PlexKind.MOVIE -> loadRelated(item)
                PlexKind.EPISODE -> {
                    item.grandparentRatingKey?.let { showRich.value = library.cachedRich(it, profile) }
                    val maxAgeMs = if (afterResume) 0L else CHILDREN_OPEN_MAX_AGE_MS
                    item.parentRatingKey?.let { library.refreshChildren(it, profile, maxAgeMs) }
                }
                else -> Unit
            }
        }
    }

    private suspend fun loadRelated(item: PlexItem) {
        related.value = library.related(ratingKey, profile)
        val tag = rich.value?.collection ?: return
        val section = item.sectionKey ?: return
        collection.value = library.collection(section, tag, PlexKind.MOVIE, profile)
    }

    fun play() {
        val current = state.value
        val option = current.model?.default ?: return
        val item = current.item ?: return
        viewModelScope.launch { actions.play(item, option)?.let(message::show) }
    }

    fun pick(option: PlayOption) {
        val item = state.value.item ?: return
        viewModelScope.launch { actions.pick(item, option)?.let(message::show) }
    }

    fun runAction(action: PlayAction) {
        val item = state.value.item ?: return
        viewModelScope.launch { actions.runAction(item, action)?.let(message::show) }
    }

    fun chooseStreams(audio: Long?, subtitle: Long?) {
        val partId = state.value.detail?.partId ?: return
        viewModelScope.launch {
            if (library.selectStreams(partId, audio, subtitle, profile)) refresh() else message.show(PLEX_UNREACHABLE_MESSAGE)
        }
    }

    class Factory(private val create: () -> DetailsViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
