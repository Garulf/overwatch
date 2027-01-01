package com.garulf.overwatch.backup

import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.games.SteamArtPin
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.remote.RemoteBindings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.stream.StreamingSettings
import kotlinx.serialization.Serializable

const val BACKUP_SCHEMA_VERSION = 6

@Serializable
data class BackupFile(
    val schemaVersion: Int,
    val exportedAt: String,
    val device: String,
    val launcher: LauncherSection,
    val profiles: List<ProfileSection>,
    val integrations: IntegrationsSection = IntegrationsSection(),
    val secrets: SecretsSection? = null,
    /** Manual Steam art choices for host apps; null in a backup from before they existed, which leaves the current ones alone. */
    val steamArtPins: List<SteamArtPin>? = null,
    val remote: RemoteSection? = null,
    val undoCategories: Set<RestoreCategory>? = null,
)

@Serializable
data class RemoteSection internal constructor(internal val buttons: RemoteBindings)

@Serializable
data class LauncherSection(
    val location: GeoLocation?,
    val unit: TemperatureUnit,
    val lowEffects: Boolean,
    val appsOrder: AppOrder,
    val pickerRule: String? = null,
    val uiSounds: Boolean? = null,
    val navigationSounds: Boolean? = null,
    val showToasts: Boolean? = null,
    val mutedNotices: List<String>? = null,
    val uiScale: Int? = null,
    val screenSize: Int? = null,
    val autoUiScale: Boolean? = null,
    val autoScreenSize: Boolean? = null,
    val interfaceStyle: String? = null,
    val colorMode: String? = null,
    val featuredRow: Boolean? = null,
    val statusBar: StatusSettings? = null,
    val builtInPlexPlayer: Boolean? = null,
    val liveTv: Boolean? = null,
    val liveFree: Boolean? = null,
    val liveTuner: Boolean? = null,
    val liveChangeOnRest: Boolean? = null,
    val recentPortraits: Boolean? = null,
    val lockedAreas: List<String>? = null,
    val streaming: StreamingSettings? = null,
    val tvSyncEnabled: Boolean? = null,
)

@Serializable
data class ProfileSection(
    val id: String,
    val apps: List<AppPrefEntry>,
    val playDefaults: List<PlayDefaultEntry> = emptyList(),
    val steamId: String? = null,
    val youtubeChannels: List<String> = emptyList(),
    val name: String? = null,
    val avatar: String? = null,
    val accent: String? = null,
    val pinHash: String? = null,
    val plexUser: PlexUserLink? = null,
    val youtubeAccountChannels: List<String> = emptyList(),
    val canChangeSettings: Boolean = false,
    val canViewCameras: Boolean = false,
    val canWatchLive: Boolean = false,
) {
    override fun toString(): String =
        "ProfileSection(id=$id, apps=$apps, playDefaults=$playDefaults, steamId=$steamId, youtubeChannels=$youtubeChannels, " +
            "name=$name, avatar=$avatar, accent=$accent, pinHash=${if (pinHash == null) "null" else "***"}, plexUser=$plexUser, " +
            "youtubeAccountChannels=$youtubeAccountChannels, canChangeSettings=$canChangeSettings, canViewCameras=$canViewCameras, " +
            "canWatchLive=$canWatchLive)"
}

@Serializable
data class AppPrefEntry(
    val packageName: String,
    val pinned: Boolean,
    val hidden: Boolean,
    val pinOrder: Int,
)

@Serializable
data class IntegrationsSection(val plex: PlexServerConfig? = null, val gameHost: GameHostConfig? = null)

@Serializable
data class SecretsSection(
    val plexAccountToken: String? = null,
    val plexServerToken: String? = null,
    val steamApiKey: String? = null,
    val plexProfileTokens: Map<String, PlexProfileTokens> = emptyMap(),
    val youtubeOAuthClient: GoogleOAuthClient? = null,
    val youtubeAccounts: Map<String, YouTubeAccount> = emptyMap(),
) {
    override fun toString(): String =
        "SecretsSection(plexAccountToken=***, plexServerToken=***, steamApiKey=***, plexProfileTokens=***, " +
            "youtubeOAuthClient=***, youtubeAccounts=***)"
}
