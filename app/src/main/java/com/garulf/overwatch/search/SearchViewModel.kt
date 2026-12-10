package com.garulf.overwatch.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.itemKey
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SearchResult {
    data class App(val app: LaunchableApp) : SearchResult
    data class Media(val item: PlexItem) : SearchResult
    data class Game(val entry: GameEntry) : SearchResult
}

val SearchResult.key: String
    get() = when (this) {
        is SearchResult.App -> appHitKey(app)
        is SearchResult.Media -> item.itemKey
        is SearchResult.Game -> entry.key
    }

class SearchViewModel(
    apps: Flow<List<LaunchableApp>?>,
    movies: Flow<List<PlexItem>?>,
    shows: Flow<List<PlexItem>?>,
    games: Flow<List<GameEntry>?>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val openPage: (Page) -> Unit,
    rankDispatcher: CoroutineDispatcher = Dispatchers.Default,
    hostId: Flow<String?> = flowOf(null),
) : ViewModel() {
    private val transientMessage = TransientMessage(viewModelScope)
    private val queryText = MutableStateFlow("")

    val query: StateFlow<String> = queryText

    val results: StateFlow<List<SearchResult>> = combine(apps, movies, shows, games.catch { emit(null) }.onStart { emit(null) }, queryText) { appList, movieList, showList, gameList, text ->
        rank(text, appList.orEmpty(), movieList.orEmpty() + showList.orEmpty(), gameList.orEmpty())
    }.flowOn(rankDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), emptyList())

    val message: StateFlow<String?> = transientMessage.text

    /** The paired host's id, for reading cached host art. Reading it never contacts the PC. */
    val hostId: StateFlow<String?> = hostId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), null)

    fun setQuery(text: String) {
        queryText.value = text
    }

    fun launch(app: LaunchableApp) {
        viewModelScope.launch {
            if (launchApp(app) == LaunchResult.NotFound) transientMessage.show(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    fun open(media: SearchResult.Media) = openPage(pageFor(media.item))

    fun open(game: SearchResult.Game) = openPage(Page.Game(game.entry.key))

    class Factory(private val create: () -> SearchViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}

private fun rank(text: String, apps: List<LaunchableApp>, plex: List<PlexItem>, games: List<GameEntry>): List<SearchResult> {
    val appsByKey = apps.associateBy(::appHitKey)
    val plexByKey = plex.associateBy { it.itemKey }
    val gamesByKey = games.associateBy { it.key }
    return rankAll(text, appsByKey.values.toList(), plexByKey.values.toList(), gamesByKey.values.toList()).mapNotNull { hit ->
        appsByKey[hit.key]?.let { SearchResult.App(it) }
            ?: plexByKey[hit.key]?.let { SearchResult.Media(it) }
            ?: gamesByKey[hit.key]?.let { SearchResult.Game(it) }
    }
}
