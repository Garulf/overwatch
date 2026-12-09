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
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
private const val MESSAGE_MS = 3_000L
private const val STOP_SHARING_AFTER_MS = 5_000L

class HomeViewModel(
    apps: Flow<List<LaunchableApp>?>,
    launchStats: Flow<List<LaunchStat>>,
    appPrefs: Flow<List<AppPref>>,
    weather: StateFlow<WeatherState>,
    lowEffects: Flow<Boolean>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
    private val refreshWeather: suspend () -> Unit,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)
    private var messageJob: Job? = null

    private val shelf: Flow<List<ShelfEntry>?> =
        combine(apps, launchStats, appPrefs) { appList, stats, prefs ->
            appList?.let { buildRecentShelf(it, stats, prefs) }
        }

    val state: StateFlow<HomeUiState> =
        combine(shelf, weather, lowEffects, message, ::HomeUiState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
                HomeUiState(shelf = null, weather = weather.value, lowEffects = false, message = null),
            )

    fun launch(entry: ShelfEntry) {
        viewModelScope.launch {
            if (launchApp(entry.app) == LaunchResult.NotFound) showMessage(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    fun onResume() {
        viewModelScope.launch { refreshWeather() }
    }

    fun statLine(entry: ShelfEntry, now: Instant): String =
        formatLastOpened(entry.lastLaunchedAt?.let(Instant::ofEpochMilli), now, zone())

    private fun showMessage(text: String) {
        messageJob?.cancel()
        message.value = text
        messageJob = viewModelScope.launch {
            delay(MESSAGE_MS)
            message.value = null
        }
    }

    class Factory(private val create: () -> HomeViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
