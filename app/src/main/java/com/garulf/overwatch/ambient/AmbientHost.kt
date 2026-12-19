package com.garulf.overwatch.ambient

import android.app.KeyguardManager
import android.os.PowerManager
import android.os.UserManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.status.SceneMonitor
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Composable
internal fun AmbientHost(container: AppContainer, onPlayback: () -> Unit) {
    val exit by rememberUpdatedState(onPlayback)
    var mode by remember { mutableStateOf<AmbientMode?>(null) }
    LaunchedEffect(container) {
        val context = container.context
        val monitor = SceneMonitor(context)
        val users = context.getSystemService(UserManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        while (true) {
            mode = withContext(Dispatchers.IO) {
                ambientMode(
                    playing = monitor.poll().playing,
                    interactive = power?.isInteractive == true,
                    foreground = users?.isUserForeground == true,
                    unlocked = users?.isUserUnlocked == true && keyguard?.isDeviceLocked == false && !keyguard.isKeyguardLocked,
                )
            }
            if (mode == AmbientMode.EXIT) {
                exit()
                break
            }
            delay(1_000)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val access = mode?.takeUnless { it == AmbientMode.EXIT } ?: return@Box
        val active by container.profileSession.active.collectAsStateWithLifecycle()
        val viewer by container.mediaViewer.collectAsStateWithLifecycle()
        val switching by container.managedUsers.transition.state.collectAsStateWithLifecycle()
        val profile = ambientViewer(active, viewer, access, switching != null || LocalProfilePickerOpen.current)
        val now by rememberMinuteTick()
        key(profile) {
            if (profile == null) AmbientScreen(now) else ProfileScenes(container, profile, now)
        }
    }
}

@Composable
private fun ProfileScenes(container: AppContainer, profile: ProfileId, now: Instant) {
    val options by remember { AmbientPreferences(profile).observe(container.context) }.collectAsStateWithLifecycle(null)
    val lowEffects by remember { container.settingsStore.settings.map { it.lowEffects } }.collectAsStateWithLifecycle(true)
    val config = options ?: return
    val weather = if (config.weather) {
        val state by container.weatherRepository.state.collectAsStateWithLifecycle()
        weatherPanel(state, now.toEpochMilli())
    } else null
    val favorites = if (config.home) rememberFavorites(container) else emptyList()
    val art = if (config.plex) rememberLibrary(container, profile) else emptyList()
    key(art, lowEffects) {
        AmbientScreen(now, config, lowEffects, weather, favorites, art, container.imageLoader)
    }
}

@Composable
private fun rememberLibrary(container: AppContainer, profile: ProfileId): List<AmbientArt> {
    val plex = container.plexRepository
    val viewer by remember(plex, profile) { plex.viewer(profile) }.collectAsStateWithLifecycle(null)
    val status by remember(plex, profile) { plex.status(profile) }.collectAsStateWithLifecycle(PlexStatus.Loading)
    if (viewer == null || status != PlexStatus.Ready) return emptyList()
    return key(viewer) {
        val recent by remember { plex.recent(profile) }.collectAsStateWithLifecycle(emptyList())
        remember(recent) { ambientArt(recent).shuffled() }
    }
}

@Composable
private fun rememberFavorites(container: AppContainer): List<AmbientPanel> {
    val session by container.homeAssistant.session.collectAsStateWithLifecycle()
    val current = session ?: return emptyList()
    return key(current) {
        val state by current.state.collectAsStateWithLifecycle()
        LaunchedEffect(current) {
            while (true) {
                current.refresh()
                delay(60_000)
            }
        }
        remember(state) { favoritePanels(state) }
    }
}
