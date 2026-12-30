package com.garulf.overwatch.plex.companion

import android.app.Activity
import android.content.SharedPreferences
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.player.PlexPlayerActivity
import com.garulf.overwatch.plex.player.playbackPreferences
import com.garulf.overwatch.plex.player.plexPlayerIntent
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.startedWithoutError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val ADVERTISE_PLAYER = "advertise_player"

private fun SharedPreferences.advertising() = callbackFlow<Boolean> {
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == ADVERTISE_PLAYER || key == null) trySend(prefs.getBoolean(ADVERTISE_PLAYER, false))
    }
    registerOnSharedPreferenceChangeListener(listener)
    trySend(getBoolean(ADVERTISE_PLAYER, false))
    awaitClose { unregisterOnSharedPreferenceChangeListener(listener) }
}

internal class PlexCompanion(
    private val app: AppContainer,
    private val activeProfile: () -> ProfileId?,
) {
    private val host = MutableStateFlow<Activity?>(null)
    private val preferences = app.context.playbackPreferences()

    fun resume(activity: Activity) {
        host.value = activity
    }

    fun pause(activity: Activity) {
        host.compareAndSet(activity, null)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        app.appScope.launch {
            val foreground = host.mapLatest {
                // Keep the same port and subscriptions across the launcher-to-player transition.
                if (it == null) delay(1000)
                it != null
            }.distinctUntilChanged()
            combine(foreground, preferences.advertising(), app.plexHandoff.builtIn, app.mediaViewer) {
                visible, enabled, builtIn, profile ->
                profile.takeIf { visible && enabled && builtIn }
            }.distinctUntilChanged().flatMapLatest { profile ->
                if (profile == null) flowOf(null) else app.plexRepository.viewer(profile)
            }.distinctUntilChanged().collectLatest { viewer ->
                if (viewer == null) return@collectLatest
                withContext(Dispatchers.IO) {
                    val identity = CompanionIdentity(app.deviceIdentity.plexClientId(), app.deviceName(), BuildConfig.VERSION_NAME)
                    val server = app.plexAccount.first { it?.server?.machineId == viewer.server }?.server ?: return@withContext
                    val uris = server.connections + listOfNotNull(server.preferredUri)
                    advertise(app.context, identity, uris) { scope ->
                        CompanionRoutes(
                            scope, identity, viewer.server, uris,
                            { app.builtInPlayer.current.value?.takeIf { it.profile == viewer.profile } },
                        ) { command ->
                            withContext(Dispatchers.Main.immediate) {
                                scope.isActive && dispatch(viewer, command)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun dispatch(viewer: PlexViewer, command: PlaybackCommand): Boolean {
        val activity = host.value ?: return false
        if (activeProfile() != viewer.profile || !activity.hasWindowFocus() || activity.isFinishing ||
            !preferences.getBoolean(ADVERTISE_PLAYER, false)
        ) return false
        if (command is PlaybackCommand.Open) {
            val intent = activity.plexPlayerIntent(command.key, true, viewer.profile, viewer.server, command.offset)
            if (!startedWithoutError { activity.startActivity(intent) }) return false
            if (activity is PlexPlayerActivity) activity.finish()
            return true
        }
        return activity is PlexPlayerActivity && activity.control(viewer, command)
    }
}
