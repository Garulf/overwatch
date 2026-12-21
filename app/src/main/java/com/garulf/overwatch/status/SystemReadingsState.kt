package com.garulf.overwatch.status

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.garulf.overwatch.AppContainer

@Composable
internal fun collectSystemReadings(container: AppContainer): SystemReadings {
    val network by container.network.collectAsState()
    val weather by container.weatherRepository.state.collectAsState()
    val unread by container.notificationCenter.unseenCount.collectAsState()
    val remote by remember { container.accessories.remoteStatus }.collectAsState(null)
    val profile by container.statusRuntime.profile.collectAsState()
    val updatePending by remember { container.updatePending }.collectAsState(false)
    val music by container.statusRuntime.music.collectAsState()
    val syncing by container.statusRuntime.syncing.collectAsState()
    return SystemReadings(network, weather, unread, remote, profile, updatePending, music.track, syncing)
}

/** Every item the owner has not set to Never, as Overwatch's own top bar shows them, whatever is playing. */
@Composable
internal fun FullStatusStrip(container: AppContainer) {
    val settings by container.statusRuntime.settings.collectAsState()
    val items by container.statusRuntime.indicators.collectAsState()
    StatusStrip(settings, items, VisibleItems.everything(items), collectSystemReadings(container))
}
