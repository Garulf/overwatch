package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.settings.SettingsStore
import java.time.Instant
import kotlinx.coroutines.flow.first

interface AppPrefStore {
    suspend fun all(): List<AppPref>
    suspend fun replaceProfile(profileId: String, prefs: List<AppPref>)
}

class BackupService(
    private val settings: SettingsStore,
    private val appPrefs: AppPrefStore,
    private val deviceName: () -> String,
    private val clock: () -> Instant,
) {
    suspend fun snapshot(includeSecrets: Boolean): BackupFile {
        val current = settings.settings.first()
        val byProfile = appPrefs.all().groupBy { it.profileId }
        val profileIds = (byProfile.keys + DEFAULT_PROFILE.value).sorted()
        return BackupFile(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAt = clock().toString(),
            device = deviceName(),
            launcher = LauncherSection(current.location, current.unit, current.lowEffects, current.appsOrder),
            profiles = profileIds.map { id ->
                ProfileSection(id, byProfile[id].orEmpty().sortedBy { it.packageName }.map(::toEntry))
            },
            secrets = if (includeSecrets) SecretsSection() else null,
        )
    }

    suspend fun apply(backup: BackupFile) {
        with(backup.launcher) {
            settings.setLocation(location)
            settings.setUnit(unit)
            settings.setLowEffects(lowEffects)
            settings.setAppsOrder(appsOrder)
        }
        backup.profiles.forEach { profile ->
            appPrefs.replaceProfile(profile.id, profile.apps.map { toPref(profile.id, it) })
        }
    }

    private fun toEntry(pref: AppPref) = AppPrefEntry(pref.packageName, pref.pinned, pref.hidden, pref.pinOrder)

    private fun toPref(profileId: String, entry: AppPrefEntry) =
        AppPref(profileId, entry.packageName, entry.pinned, entry.hidden, entry.pinOrder)
}
