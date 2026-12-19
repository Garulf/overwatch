package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class HealthActions(
    val plexInstalled: () -> Boolean = { true },
    val plexStatus: Flow<PlexStatus>? = null,
    val plexRefresh: Flow<Long?> = flowOf(null),
    val steamRefresh: Flow<Long?> = flowOf(null),
    val hostRefresh: Flow<Long?> = flowOf(null),
    val host: Flow<HostState> = flowOf(HostState.NotSetUp),
    val weather: Flow<WeatherState?> = flowOf(null),
    val refreshPlex: (suspend () -> Unit)? = null,
    val refreshSteam: (suspend () -> Unit)? = null,
    val refreshChannels: (suspend () -> Unit)? = null,
    val refreshHost: (suspend () -> Unit)? = null,
    val refreshWeather: (suspend () -> Unit)? = null,
)
