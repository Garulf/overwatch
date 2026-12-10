package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.toEntity
import com.garulf.overwatch.plex.play.toEntry
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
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
        val profileIds = (byProfile.keys + defaultsByProfile.keys + DEFAULT_PROFILE.value).sorted()
        return BackupFile(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAt = clock().toString(),
            device = deviceName(),
            launcher = LauncherSection(current.location, current.unit, current.lowEffects, current.appsOrder),
            profiles = profileIds.map { id ->
                ProfileSection(
                    id,
                    byProfile[id].orEmpty().sortedBy { it.packageName }.map(::toEntry),
                    defaultsByProfile[id].orEmpty().mapNotNull { it.toEntry() }.sortedBy { it.itemKey },
                )
            },
            integrations = IntegrationsSection(current.plexServer),
            secrets = if (includeSecrets) secretsSection() else null,
        )
    }

    suspend fun apply(backup: BackupFile) {
        backup.secrets?.let {
            settings.setPlexServer(null)
            secrets.setPlex(it.toPlexSecrets())
        }
        with(backup.launcher) { settings.replaceAll(location, unit, lowEffects, appsOrder, backup.integrations.plex) }
        backup.profiles.forEach { profile ->
            appPrefs.replaceProfile(profile.id, profile.apps.map { toPref(profile.id, it) })
            playDefaults.replaceProfile(profile.id, profile.playDefaults.map { it.toEntity(profile.id) })
        }
    }

    private suspend fun secretsSection(): SecretsSection {
        val plex = secrets.plex.first()
        return SecretsSection(plex?.accountToken, plex?.serverToken)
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
