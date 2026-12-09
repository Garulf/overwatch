package com.garulf.overwatch.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SearchViewModel(
    apps: Flow<List<LaunchableApp>?>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
) : ViewModel() {
    private val transientMessage = TransientMessage(viewModelScope)
    private val queryText = MutableStateFlow("")

    val query: StateFlow<String> = queryText

    val results: StateFlow<List<LaunchableApp>> = combine(apps, queryText) { appList, text ->
        val byKey = appList.orEmpty().associateBy { it.packageName }
        rankApps(text, byKey.values.toList()).mapNotNull { byKey[it.key] }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), emptyList())

    val message: StateFlow<String?> = transientMessage.text

    fun setQuery(text: String) {
        queryText.value = text
    }

    fun launch(app: LaunchableApp) {
        viewModelScope.launch {
            if (launchApp(app) == LaunchResult.NotFound) transientMessage.show(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    class Factory(private val create: () -> SearchViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
