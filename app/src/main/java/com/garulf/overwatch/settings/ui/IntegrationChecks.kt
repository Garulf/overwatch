package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.ha.LocalHomeAssistant
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.status.LocalStatusRuntime
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.canReadTvListings

@Composable
internal fun integrationChecks(settings: LauncherSettings, actions: SettingsActions): List<SetupCheck> {
    val health = actions.health
    val mainUserLock = LocalMainUserLock.current
    val checks = mutableListOf<SetupCheck>()
    val plex by (health.plexStatus ?: actions.plex.status).collectAsStateWithLifecycle(PlexStatus.Loading)
    val plexTime by health.plexRefresh.collectAsStateWithLifecycle(null)
    checks += plexCheck(plex, plexTime, health.refreshPlex)
    if (plex == PlexStatus.Ready && !settings.builtInPlexPlayer && !installedOnResume(health.plexInstalled)) {
        checks += SetupCheck(
            "Plex playback", "Install Plex or use the built-in client.", Setting.PLAYER, Readiness.ACTION, "Review",
        )
    }
    checks += youtubeChecks(actions)

    val steam by actions.steam.status.collectAsStateWithLifecycle(SteamStatus.Loading)
    val keySet by actions.steam.keySet.collectAsStateWithLifecycle(false)
    val steamId by actions.steam.steamId.collectAsStateWithLifecycle(null)
    val steamTime by health.steamRefresh.collectAsStateWithLifecycle(null)
    checks += steamCheck(steam, keySet, !steamId.isNullOrBlank(), steamTime, health.refreshSteam)

    val host by health.host.collectAsStateWithLifecycle(HostState.NotSetUp)
    val configured by actions.moonlight.config.collectAsStateWithLifecycle()
    val paired by actions.moonlight.paired.collectAsStateWithLifecycle(false)
    val hostTime by health.hostRefresh.collectAsStateWithLifecycle(null)
    checks += hostCheck(configured != null, paired, host, hostTime, health.refreshHost)
    if (configured != null) {
        val installed = installedOnResume(actions.moonlight.moonlightInstalled)
        checks += clientCheck(settings.streaming.client, installed)
    }

    val grid by actions.grid.enabled.collectAsStateWithLifecycle(false)
    val rejected by actions.grid.rejected.collectAsStateWithLifecycle(false)
    checks += when {
        !grid -> SetupCheck("SteamGridDB", "Add a key to choose app and game artwork.", Setting.GRID, Readiness.OPTIONAL, "Add key")
        rejected -> SetupCheck("SteamGridDB", "API key rejected", Setting.GRID, Readiness.ACTION, "Replace key")
        else -> SetupCheck("SteamGridDB", "Artwork key saved", Setting.GRID)
    }

    checks += homeAssistantCheck(actions.homeAssistant)
    val runtime = LocalStatusRuntime.current
    if (runtime != null) {
        val enabled by runtime.receiverEnabled.collectAsStateWithLifecycle()
        val error by runtime.receiverError.collectAsStateWithLifecycle()
        if (enabled) {
            val issue = error ?: if (!settings.statusBar.enabled) "Turn on the status bar in Display." else null
            checks += SetupCheck(
                "Status indicators", issue ?: "Receiver enabled",
                if (!settings.statusBar.enabled && !mainUserLock) Setting.STATUS else Setting.RECEIVER,
                if (issue == null) Readiness.READY else Readiness.ACTION,
            )
        }
    }
    if (settings.location != null) {
        val weather by health.weather.collectAsStateWithLifecycle(null)
        val updated = weather?.takeIf { it.location == settings.location && it.unit == settings.unit }?.forecast?.fetchedAt
        checks += SetupCheck(
            "Weather", if (updated == null) "No current forecast" else "Forecast available", Setting.LOCATION,
            if (updated == null) Readiness.ACTION else Readiness.READY,
            lastSuccess = updated, refresh = health.refreshWeather,
        )
    } else if (!mainUserLock) {
        checks += SetupCheck("Weather", "Choose a location for the forecast.", Setting.LOCATION, Readiness.OPTIONAL)
    }
    return checks
}

@Composable
private fun youtubeChecks(actions: SettingsActions): List<SetupCheck> {
    val youtube = actions.youtube
    val account by youtube.account.account.collectAsStateWithLifecycle(null)
    val client by youtube.account.clientSet.collectAsStateWithLifecycle(false)
    val synced by youtube.account.syncedCount.collectAsStateWithLifecycle(0)
    val channels by youtube.channels.collectAsStateWithLifecycle(emptyList())
    val status by youtube.status.collectAsStateWithLifecycle(YouTubeStatus.Loading)
    val tv = youtube.tv
    val history = tv?.history?.collectAsStateWithLifecycle()?.value
    val lookup = history?.enabled == true && history.lookupEnabled
    val checks = mutableListOf(
        channelCheck(status, channels, actions.health.refreshChannels),
        subscriptionsCheck(client, account, synced, lookup),
    )
    val recommendations = tv?.recommendations?.collectAsStateWithLifecycle(false)?.value == true
    val progress = tv?.watchNext?.collectAsStateWithLifecycle(false)?.value == true && history?.enabled == true
    if (tv != null && history?.enabled == true) {
        val granted by tv.notificationAccess.collectAsStateWithLifecycle()
        checks += permissionCheck(
            "YouTube history", "Track playback on this TV", if (granted) Setting.HISTORY else Setting.HISTORY_ACCESS, granted,
        )
        if (lookup && (!client || account?.needsSignIn != false)) {
            checks += SetupCheck(
                "YouTube video lookup", "Sign in to look up videos or turn off lookup.",
                if (client) Setting.GOOGLE_ACCOUNT else Setting.GOOGLE_CLIENT, Readiness.ACTION, "Set up",
            )
        }
    }
    if (recommendations || progress) {
        val context = LocalContext.current
        var listings by remember { mutableStateOf(context.canReadTvListings()) }
        LifecycleResumeEffect(context) {
            listings = context.canReadTvListings()
            onPauseOrDispose {}
        }
        checks += permissionCheck(
            "TV listings", "YouTube recommendations and app progress",
            if (!listings) Setting.LISTINGS else if (recommendations) Setting.RECOMMENDATIONS else Setting.WATCH_NEXT, listings,
        )
    }
    if (channels.isNotEmpty() || account != null || recommendations || history?.enabled == true) {
        val installed = installedOnResume(youtube.youtubeInstalled)
        if (!installed) checks += SetupCheck("YouTube playback", "Install the YouTube TV app.", Setting.YOUTUBE, Readiness.ACTION, "Review")
    }
    return checks
}

@Composable
private fun installedOnResume(check: () -> Boolean): Boolean {
    var installed by remember(check) { mutableStateOf(check()) }
    LifecycleResumeEffect(check) {
        installed = check()
        onPauseOrDispose {}
    }
    return installed
}

@Composable
private fun homeAssistantCheck(actions: HomeAssistantActions): SetupCheck {
    val address by actions.address.collectAsStateWithLifecycle(null)
    val session = LocalHomeAssistant.current?.session?.collectAsStateWithLifecycle()?.value
    val panel = session?.state?.collectAsStateWithLifecycle()?.value
    val updated = session?.lastRefresh?.collectAsStateWithLifecycle()?.value
    val title = "Home Assistant"
    if (session == null && address == null) {
        return SetupCheck(title, "Add devices and scenes to Quick Access.", Setting.HA, Readiness.OPTIONAL, "Connect")
    }
    val state = when {
        panel?.error != null -> Readiness.ACTION
        panel == null || panel.loading -> Readiness.PENDING
        else -> Readiness.READY
    }
    return SetupCheck(
        title, panel?.error ?: if (state == Readiness.READY) "Connected" else "Connection saved. Refresh to check.",
        Setting.HA, state, if (state == Readiness.ACTION) "Reconnect" else "Configure",
        updated, session?.let { it::refresh },
    )
}
