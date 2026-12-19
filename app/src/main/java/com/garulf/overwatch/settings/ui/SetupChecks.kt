package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount

internal enum class Readiness(val label: String) {
    ACTION("Needs attention"),
    PENDING("Waiting for a check"),
    LOCKED("Owner access"),
    OPTIONAL("Optional setup"),
    READY("Ready"),
}

internal data class SetupCheck(
    val title: String,
    val detail: String,
    val setting: Setting,
    val state: Readiness = Readiness.READY,
    val action: String = "Configure",
    val lastSuccess: Long? = null,
    val refresh: (suspend () -> Unit)? = null,
)

internal fun plexCheck(status: PlexStatus, lastSuccess: Long?, refresh: (suspend () -> Unit)?): SetupCheck {
    val check = SetupCheck("Plex", "Connected", Setting.PLEX, lastSuccess = lastSuccess)
    return when (status) {
        PlexStatus.SignedOut -> SetupCheck("Plex", "Connect a Plex server.", Setting.PLEX, Readiness.OPTIONAL, "Sign in")
        PlexStatus.NeedsSignIn -> check.copy(detail = "Plex signed you out.", state = Readiness.ACTION, action = "Reconnect")
        PlexStatus.NotLinked -> SetupCheck(
            "Plex", "Choose a Plex Home user for this profile.", Setting.PLEX_USER, Readiness.ACTION, "Link user",
        )
        PlexStatus.Unreachable -> check.copy(detail = "Server unreachable", state = Readiness.ACTION, refresh = refresh)
        PlexStatus.Loading -> check.copy(detail = "Checking server", state = Readiness.PENDING)
        PlexStatus.Ready -> check.copy(refresh = refresh)
    }
}

internal fun steamCheck(
    status: SteamStatus,
    hasKey: Boolean,
    hasId: Boolean,
    lastSuccess: Long?,
    refresh: (suspend () -> Unit)?,
): SetupCheck {
    val check = SetupCheck("Steam library", "Connected", Setting.STEAM, lastSuccess = lastSuccess)
    return when {
        !hasKey -> SetupCheck(
            check.title, "Add a Steam Web API key.", Setting.STEAM_KEY,
            if (hasId) Readiness.ACTION else Readiness.OPTIONAL, "Add key",
        )
        !hasId -> SetupCheck(check.title, "Add this profile’s SteamID64.", Setting.STEAM_ID, Readiness.ACTION, "Add ID")
        status == SteamStatus.KeyRejected -> check.copy(
            detail = "Steam rejected the API key.", state = Readiness.ACTION, setting = Setting.STEAM_KEY, action = "Replace key",
        )
        status == SteamStatus.Private -> check.copy(
            detail = "Make game details public in Steam or check the SteamID64.",
            state = Readiness.ACTION, setting = Setting.STEAM_ID, refresh = refresh,
        )
        status == SteamStatus.Unreachable -> check.copy(detail = "Steam unreachable", state = Readiness.ACTION, refresh = refresh)
        status == SteamStatus.Ready -> check.copy(refresh = refresh)
        else -> check.copy(detail = "Library not checked yet", state = Readiness.PENDING, refresh = refresh)
    }
}

internal fun channelCheck(
    status: YouTubeStatus,
    channels: List<ChannelInfo>,
    refresh: (suspend () -> Unit)?,
): SetupCheck {
    if (status == YouTubeStatus.NotSetUp) {
        return SetupCheck("YouTube channels", "Follow a channel without signing in.", Setting.ADD_CHANNEL, Readiness.OPTIONAL, "Add channel")
    }
    val state = when {
        status == YouTubeStatus.Loading -> Readiness.PENDING
        status == YouTubeStatus.Unreachable || status is YouTubeStatus.Ready && status.failing > 0 -> Readiness.ACTION
        else -> Readiness.READY
    }
    return SetupCheck(
        "YouTube channels", youtubeSubtitle(status, channels.size), Setting.YOUTUBE, state,
        lastSuccess = channels.mapNotNull { it.lastSuccessAt }.maxOrNull(), refresh = refresh,
    )
}

internal fun subscriptionsCheck(client: Boolean, account: YouTubeAccount?, synced: Int, lookup: Boolean): SetupCheck {
    val missing = if (lookup || synced > 0 || account != null) Readiness.ACTION else Readiness.OPTIONAL
    val title = "YouTube subscriptions"
    return when {
        !client -> SetupCheck(title, "Set up a Google Cloud client to sync subscriptions.", Setting.GOOGLE_CLIENT, missing)
        account == null -> SetupCheck(title, "Sign in to Google for this profile.", Setting.GOOGLE_ACCOUNT, missing, "Sign in")
        account.needsSignIn -> SetupCheck(
            title, "Google signed you out.", Setting.GOOGLE_ACCOUNT, Readiness.ACTION, "Reconnect", account.lastSyncAt,
        )
        account.lastSyncAt == null -> SetupCheck(title, "Signed in. No successful sync yet.", Setting.SYNC, Readiness.PENDING, "Sync now")
        else -> SetupCheck(title, "Signed in · $synced channels", Setting.SYNC, action = "Sync now", lastSuccess = account.lastSyncAt)
    }
}

internal fun hostCheck(
    configured: Boolean,
    paired: Boolean,
    state: HostState,
    lastSuccess: Long?,
    refresh: (suspend () -> Unit)?,
): SetupCheck {
    val pc = "Gaming PC"
    if (!configured) return SetupCheck(pc, "Add the address of your streaming host.", Setting.PC, Readiness.OPTIONAL, "Add PC")
    val check = SetupCheck(pc, "Online and paired", Setting.PC, lastSuccess = lastSuccess, refresh = refresh)
    return when {
        !paired -> check.copy(detail = "Pair this TV with the PC.", setting = Setting.PAIR, state = Readiness.ACTION, action = "Pair")
        state == HostState.Asleep -> check.copy(detail = "PC asleep or unreachable", state = Readiness.ACTION)
        state == HostState.Waking -> check.copy(detail = "Waking the PC", state = Readiness.PENDING, refresh = null)
        state !is HostState.Awake -> check.copy(detail = "Pairing saved. Check the connection.", state = Readiness.PENDING)
        !state.paired -> check.copy(detail = "PC no longer accepts this pairing.", state = Readiness.ACTION, setting = Setting.MOONLIGHT)
        else -> check
    }
}

internal fun clientCheck(client: StreamClient, installed: Boolean): SetupCheck =
    if (client == StreamClient.MOONLIGHT_APP && !installed) {
        SetupCheck("Game streaming", "Install Moonlight or use the built-in client.", Setting.CLIENT, Readiness.ACTION, "Choose client")
    } else {
        SetupCheck("Game streaming", "Using ${client.label}", Setting.CLIENT)
    }

internal fun permissionCheck(title: String, feature: String, setting: Setting, granted: Boolean, needed: Boolean = true) =
    when {
        granted -> SetupCheck(title, "Allowed · $feature", setting, action = "Manage")
        needed -> SetupCheck(title, "Access required · $feature", setting, Readiness.ACTION, "Review")
        else -> SetupCheck(title, "Off · $feature", setting, Readiness.OPTIONAL, "Review")
    }
