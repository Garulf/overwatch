package com.garulf.overwatch.plex.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val LIBRARY_OPEN_MAX_AGE_MS = 15 * 60_000L
private const val DETAILS_KEPT = 40

data class LibraryUiState(
    val items: List<PlexItem>?,
    val continueItems: List<PlexItem>,
    val sort: LibrarySort,
    val status: PlexStatus,
    val total: Int? = null,
    val profileName: String = "",
    val builtIn: Boolean = false,
)

class LibraryViewModel(
    private val kind: PlexKind,
    private val profile: ProfileId,
    private val library: PlexLibrary,
    private val sortDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val profileName: Flow<String> = flowOf(""),
    val browser: PlexBrowser? = null,
) : ViewModel() {
    private val sort = MutableStateFlow(LibrarySort.RECENTLY_ADDED)
    private var refreshJob: Job? = null

    private data class Sorted(val sort: LibrarySort, val items: List<PlexItem>?, val total: Int?, val builtIn: Boolean)

    private val sorted = combine(library.library(kind, profile), sort, browser?.enabled ?: flowOf(false)) { items, sort, enabled ->
        val selected = if (enabled) LibrarySort.RECENTLY_ADDED else sort
        Sorted(selected, items?.let { sortLibrary(it, selected) }, items?.size, enabled)
    }.flowOn(sortDispatcher)

    val state: StateFlow<LibraryUiState> = combine(
        sorted,
        library.continueWatching(profile),
        library.status(profile),
        profileName,
    ) { sorted, continuing, status, name ->
        LibraryUiState(sorted.items, continueFor(kind, continuing), sorted.sort, status, sorted.total, name, sorted.builtIn)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
        LibraryUiState(null, emptyList(), LibrarySort.RECENTLY_ADDED, PlexStatus.Loading),
    )

    init {
        onOpen()
    }

    fun onOpen() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            launch { library.refreshContinue(profile) }
            library.refreshLibraries(profile, LIBRARY_OPEN_MAX_AGE_MS)
        }
    }

    private val details = object : LinkedHashMap<String, PlexDetail>(DETAILS_KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, PlexDetail>): Boolean = size > DETAILS_KEPT
    }

    internal fun knownDetail(item: PlexItem): PlexDetail? = details[item.ratingKey]

    /** The logo, ratings and streams the library list leaves out. */
    internal suspend fun detail(item: PlexItem): PlexDetail? = knownDetail(item)
        ?: try {
            (library.refreshItem(item.ratingKey, profile) as? ItemRefresh.Ok)?.detail?.also { details[item.ratingKey] = it }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("LibraryViewModel", "Details for a library title failed (${e::class.java.simpleName})")
            null
        }

    fun setSort(sort: LibrarySort) {
        this.sort.value = sort
    }

    class Factory(private val create: () -> LibraryViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
