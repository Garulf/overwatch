package com.garulf.overwatch.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.buildRecentShelf
import com.garulf.overwatch.shelf.formatLastOpened
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val shelf: List<ShelfEntry>?,
    val weather: WeatherState,
    val lowEffects: Boolean,
    val message: String?,
)

const val APP_NOT_INSTALLED_MESSAGE = "That app is no longer installed."

class HomeViewModel(
    private val apps: StateFlow<List<LaunchableApp>?>,
    launchStats: Flow<List<LaunchStat>>,
    appPrefs: Flow<List<AppPref>>,
    weather: StateFlow<WeatherState>,
    lowEffects: Flow<Boolean>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val refreshWeather: suspend () -> Unit,
    private val refreshApps: () -> Unit = {},
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val message = TransientMessage(viewModelScope)

    private val shelf: Flow<List<ShelfEntry>?> =
        combine(apps, launchStats, appPrefs) { appList, stats, prefs ->
            appList?.let { buildRecentShelf(it, stats, prefs) }
        }

    val state: StateFlow<HomeUiState> =
        combine(shelf, weather, lowEffects, message.text, ::HomeUiState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
                HomeUiState(shelf = null, weather = weather.value, lowEffects = false, message = null),
            )

    fun launch(entry: ShelfEntry, onStarted: () -> Unit = {}) {
        viewModelScope.launch {
            when (launchApp(entry.app)) {
                LaunchResult.Started -> onStarted()
                LaunchResult.NotFound -> message.show(APP_NOT_INSTALLED_MESSAGE)
            }
        }
    }

    fun onResume() {
        if (apps.value == null) refreshApps()
        viewModelScope.launch { refreshWeather() }
    }

    fun statLine(entry: ShelfEntry, now: Instant): String =
        formatLastOpened(entry.lastLaunchedAt?.let(Instant::ofEpochMilli), now, zone())

    class Factory(private val create: () -> HomeViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
