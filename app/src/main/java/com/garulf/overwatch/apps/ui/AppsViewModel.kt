package com.garulf.overwatch.apps.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.movePinned
import com.garulf.overwatch.apps.pin
import com.garulf.overwatch.apps.setHidden
import com.garulf.overwatch.apps.unpin
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shelf.sortApps
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val ORDER_SAVE_DEBOUNCE_MS = 500L

class AppsViewModel(
    apps: Flow<List<LaunchableApp>?>,
    launchStats: Flow<List<LaunchStat>>,
    private val appPrefs: Flow<List<AppPref>>,
    storedOrder: Flow<AppOrder>,
    private val saveOrder: suspend (AppOrder) -> Unit,
    private val savePrefs: suspend (List<AppPref>) -> Unit,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val profileId: String,
) : ViewModel() {
    private val transientMessage = TransientMessage(viewModelScope)

    private val chosenOrder = MutableStateFlow<AppOrder?>(null)
    private var latestStored: AppOrder? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            storedOrder.collect { stored ->
                latestStored = stored
                if (stored == chosenOrder.value) chosenOrder.value = null
            }
        }
    }

    val order: StateFlow<AppOrder> =
        combine(storedOrder, chosenOrder) { stored, chosen -> chosen ?: stored }.share(AppOrder.A_TO_Z)

    val apps: StateFlow<List<LaunchableApp>?> =
        combine(apps, launchStats, appPrefs, order) { appList, stats, prefs, order ->
            appList?.let { sortApps(it, stats, prefs, order) }
        }.share(null)

    val pinned: StateFlow<List<String>> = appPrefs
        .map { prefs -> prefs.filter { it.pinned }.sortedBy { it.pinOrder }.map { it.packageName } }
        .share(emptyList())

    val message: StateFlow<String?> = transientMessage.text

    fun setOrder(order: AppOrder) {
        chosenOrder.value = order.takeUnless { it == latestStored }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(ORDER_SAVE_DEBOUNCE_MS)
            saveOrder(order)
        }
    }

    fun launch(app: LaunchableApp) {
        viewModelScope.launch {
            if (launchApp(app) == LaunchResult.NotFound) transientMessage.show(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    fun togglePin(app: LaunchableApp) = editPrefs { prefs ->
        if (prefs.any { it.packageName == app.packageName && it.pinned }) unpin(prefs, app.packageName)
        else pin(prefs, app.packageName, profileId)
    }

    fun hide(app: LaunchableApp) = editPrefs { setHidden(it, app.packageName, hidden = true, profileId = profileId) }

    fun move(app: LaunchableApp, delta: Int) = editPrefs { movePinned(it, app.packageName, delta) }

    private fun editPrefs(change: (List<AppPref>) -> List<AppPref>) {
        viewModelScope.launch {
            val changed = change(appPrefs.first())
            if (changed.isNotEmpty()) savePrefs(changed)
        }
    }

    private fun <T> Flow<T>.share(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), initial)

    class Factory(private val create: () -> AppsViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
