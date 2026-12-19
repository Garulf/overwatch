package com.garulf.overwatch.settings

import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.data.HOST_APPS_KEY
import com.garulf.overwatch.data.steamOwnedKey
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.HealthActions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalCoroutinesApi::class)
internal fun AppContainer.healthActions(profile: ProfileId): HealthActions = HealthActions(
    plexInstalled = { packageCheck.installed(PLEX_PACKAGE) },
    plexStatus = plexRepository.status(profile),
    plexRefresh = plexRepository.cacheId(profile).flatMapLatest { id ->
        if (id == null) flowOf(null) else database.plexDao().observeLastRefresh(id)
    },
    steamRefresh = settingsStore.settings.map { it.steamIds[profile.value] }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else database.steamDao().observeFetchedAt(profile.value, steamOwnedKey(id))
    },
    hostRefresh = pairingStore.pairing.map { it?.hostUniqueId }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else database.steamDao().observeFetchedAt(id, HOST_APPS_KEY)
    },
    host = gameHost.state,
    weather = weatherRepository.state,
    refreshPlex = { plexRepository.refreshContinue(profile, 0) },
    refreshSteam = { steamRepository.refresh(profile, 0) },
    refreshChannels = { youtubeRepository.refresh(profile, 0) },
    refreshHost = {
        val state = gameHost.check()
        if (state is HostState.Awake && state.paired) gameHost.refreshApps(0)
    },
    refreshWeather = weatherRepository::refreshNow,
)
