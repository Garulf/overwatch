package com.garulf.overwatch.backup

import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import kotlinx.serialization.Serializable

const val BACKUP_SCHEMA_VERSION = 4

@Serializable
data class BackupFile(
    val schemaVersion: Int,
    val exportedAt: String,
    val device: String,
    val launcher: LauncherSection,
    val profiles: List<ProfileSection>,
    val integrations: IntegrationsSection = IntegrationsSection(),
    val secrets: SecretsSection? = null,
)

@Serializable
data class LauncherSection(
    val location: GeoLocation?,
    val unit: TemperatureUnit,
    val lowEffects: Boolean,
    val appsOrder: AppOrder,
)

@Serializable
data class ProfileSection(
    val id: String,
    val apps: List<AppPrefEntry>,
    val playDefaults: List<PlayDefaultEntry> = emptyList(),
    val steamId: String? = null,
    val youtubeChannels: List<String> = emptyList(),
)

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
) {
    override fun toString(): String = "SecretsSection(plexAccountToken=***, plexServerToken=***, steamApiKey=***)"
}
