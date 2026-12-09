package com.garulf.overwatch.plex.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val LIBRARY_OPEN_MAX_AGE_MS = 15 * 60_000L

data class LibraryUiState(
    val items: List<PlexItem>?,
    val continueItems: List<PlexItem>,
    val sort: LibrarySort,
    val status: PlexStatus,
)

class LibraryViewModel(
    private val kind: PlexKind,
    private val profile: ProfileId,
    private val library: PlexLibrary,
) : ViewModel() {
    private val sort = MutableStateFlow(LibrarySort.RECENTLY_ADDED)
    private var refreshJob: Job? = null

    val state: StateFlow<LibraryUiState> = combine(
        library.library(kind, profile),
        library.continueWatching(profile),
        sort,
        library.status,
    ) { items, continuing, sort, status ->
        LibraryUiState(items?.let { sortLibrary(it, sort) }, continueFor(kind, continuing), sort, status)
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
            library.refreshLibraries(profile, LIBRARY_OPEN_MAX_AGE_MS)
            library.refreshContinue(profile)
        }
    }

    fun setSort(sort: LibrarySort) {
        this.sort.value = sort
    }

    class Factory(private val create: () -> LibraryViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
