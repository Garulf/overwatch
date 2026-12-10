package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.toEntity
import com.garulf.overwatch.plex.play.toEntry
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.steam.parseSteamApiKey
import com.garulf.overwatch.steam.parseSteamId
import com.garulf.overwatch.youtube.sanitizeChannels
import java.time.Instant
import kotlinx.coroutines.flow.first

interface AppPrefStore {
    suspend fun all(): List<AppPref>
    suspend fun replaceProfile(profileId: String, prefs: List<AppPref>)
}

class BackupService(
    private val settings: SettingsStore,
    private val secrets: SecretStore,
    private val appPrefs: AppPrefStore,
    private val playDefaults: PlayDefaultStore,
    private val deviceName: () -> String,
    private val clock: () -> Instant,
) {
    suspend fun snapshot(includeSecrets: Boolean): BackupFile {
        val current = settings.settings.first()
        val byProfile = appPrefs.all().groupBy { it.profileId }
        val defaultsByProfile = playDefaults.all().groupBy { it.profileId }
        val profileIds = (byProfile.keys + defaultsByProfile.keys + current.steamIds.keys + current.youtubeChannels.keys + DEFAULT_PROFILE.value).sorted()
        return BackupFile(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAt = clock().toString(),
            device = deviceName(),
            launcher = LauncherSection(current.location, current.unit, current.lowEffects, current.appsOrder),
            profiles = profileIds.map { id ->
                ProfileSection(
                    id,
                    byProfile[id].orEmpty().sortedBy { it.packageName }.map(::toEntry),
                    defaultsByProfile[id].orEmpty().map { it.toEntry() }.sortedBy { it.itemKey },
                    current.steamIds[id],
                    current.youtubeChannels[id].orEmpty(),
                )
            },
            integrations = IntegrationsSection(current.plexServer, current.gameHost),
            secrets = if (includeSecrets) secretsSection() else null,
        )
    }

    suspend fun apply(backup: BackupFile) {
        backup.secrets?.let {
            settings.setPlexServer(null)
            secrets.setPlex(it.toPlexSecrets())
            if (backup.schemaVersion >= 3) secrets.setSteamApiKey(it.steamApiKey?.let(::parseSteamApiKey))
        }
        val keepsGames = backup.schemaVersion < 3
        val current = settings.settings.first()
        val steamIds = if (keepsGames) current.steamIds else backup.profiles.mapNotNull { p -> p.steamId?.let(::parseSteamId)?.let { p.id to it } }.toMap()
        val gameHost = if (keepsGames) current.gameHost else backup.integrations.gameHost ?: current.gameHost
        val youtubeChannels = if (backup.schemaVersion < 4) {
            current.youtubeChannels
        } else {
            backup.profiles.associate { it.id to sanitizeChannels(it.youtubeChannels) }.filterValues { it.isNotEmpty() }
        }
        with(backup.launcher) {
            settings.replaceAll(location, unit, lowEffects, appsOrder, backup.integrations.plex, steamIds, gameHost, youtubeChannels)
        }
        backup.profiles.forEach { profile ->
            appPrefs.replaceProfile(profile.id, profile.apps.map { toPref(profile.id, it) })
            playDefaults.replaceProfile(profile.id, profile.playDefaults.map { it.toEntity(profile.id) })
        }
    }

    private suspend fun secretsSection(): SecretsSection {
        val plex = secrets.plex.first()
        return SecretsSection(plex?.accountToken, plex?.serverToken, secrets.steamApiKey.first()?.value)
    }

    private fun SecretsSection.toPlexSecrets(): PlexSecrets? {
        val account = plexAccountToken?.takeIf { it.isNotEmpty() } ?: return null
        val server = plexServerToken?.takeIf { it.isNotEmpty() } ?: return null
        return PlexSecrets(account, server)
    }

    private fun toEntry(pref: AppPref) = AppPrefEntry(pref.packageName, pref.pinned, pref.hidden, pref.pinOrder)

    private fun toPref(profileId: String, entry: AppPrefEntry) =
        AppPref(profileId, entry.packageName, entry.pinned, entry.hidden, entry.pinOrder)
}
