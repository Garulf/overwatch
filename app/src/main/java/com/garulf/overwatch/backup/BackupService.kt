package com.garulf.overwatch.backup

import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.decodeMutedFamilies
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.games.NoSteamArtPins
import com.garulf.overwatch.games.SteamArtPinStore
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.toEntity
import com.garulf.overwatch.plex.play.toEntry
import com.garulf.overwatch.profile.MAX_NAME_LENGTH
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileEraser
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.StoredProfile
import com.garulf.overwatch.profile.normalizeProfiles
import com.garulf.overwatch.profile.toProfile
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.decodeLockedAreas
import com.garulf.overwatch.steam.parseSteamApiKey
import com.garulf.overwatch.steam.parseSteamId
import com.garulf.overwatch.youtube.sanitizeChannels
import java.time.Instant
import kotlinx.coroutines.flow.first

interface AppPrefStore {
    suspend fun all(): List<AppPref>
    suspend fun replaceProfile(profileId: String, prefs: List<AppPref>)
}

private val importableId = Regex("^p[0-9a-f]{8}$")

internal fun importedProfiles(sections: List<ProfileSection>): List<Profile> =
    normalizeProfiles(
        sections.filter { it.id == OWNER_PROFILE.value || importableId.matches(it.id) }.mapNotNull { section ->
            val name = section.name?.trim()?.take(MAX_NAME_LENGTH)?.ifBlank { null } ?: fallbackName(section.id)
            StoredProfile(section.id, name, section.avatar.orEmpty(), section.accent.orEmpty(), section.pinHash, section.plexUser)
                .toProfile()
        },
    )

private fun fallbackName(id: String) = if (id == OWNER_PROFILE.value) OWNER_SEED.name else id.take(MAX_NAME_LENGTH)

class BackupService(
    private val settings: SettingsStore,
    private val secrets: SecretStore,
    private val appPrefs: AppPrefStore,
    private val playDefaults: PlayDefaultStore,
    private val eraser: ProfileEraser,
    private val deviceName: () -> String,
    private val clock: () -> Instant,
    private val artPins: SteamArtPinStore = NoSteamArtPins,
) {
    suspend fun snapshot(includeSecrets: Boolean): BackupFile {
        val current = settings.settings.first()
        val byProfile = appPrefs.all().groupBy { it.profileId }
        val defaultsByProfile = playDefaults.all().groupBy { it.profileId }
        val listed = current.profiles.map { it.id.value }.toSet()
        return BackupFile(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            exportedAt = clock().toString(),
            device = deviceName(),
            launcher = LauncherSection(
                current.location, current.unit, current.lowEffects, current.appsOrder, current.pickerRule.name,
                current.uiSounds, current.navigationSounds,
                showToasts = current.showToasts,
                statusBar = current.statusBar,
                builtInPlexPlayer = current.builtInPlexPlayer,
                recentPortraits = current.recentPortraits,
                streaming = current.streaming,
                uiScale = current.display.uiScale,
                screenSize = current.display.screenSize,
                autoUiScale = current.display.autoUiScale,
                autoScreenSize = current.display.autoScreenSize,
                mutedNotices = (NoticeFamily.entries - current.noticeFamilies).map { it.name },
                lockedAreas = current.locks.locked.map { it.name }.sorted(),
                tvSyncEnabled = settings.tvSyncEnabled.first(),
            ),
            profiles = current.profiles.map { profile ->
                val id = profile.id.value
                ProfileSection(
                    id,
                    byProfile[id].orEmpty().sortedBy { it.packageName }.map(::toEntry),
                    defaultsByProfile[id].orEmpty().map { it.toEntry() }.sortedBy { it.itemKey },
                    current.steamIds[id],
                    current.youtubeChannels[id].orEmpty(),
                    profile.name,
                    profile.avatar.name,
                    profile.accent.name,
                    profile.pinHash,
                    profile.plexUser,
                    current.youtubeAccountChannels[id].orEmpty(),
                    canChangeSettings = profile.id in current.locks.allowed,
                )
            },
            integrations = IntegrationsSection(current.plexServer, current.gameHost),
            secrets = if (includeSecrets) secretsSection(listed) else null,
            steamArtPins = artPins.pins(),
        )
    }

    suspend fun apply(backup: BackupFile) {
        val current = settings.settings.first()
        val incoming = if (backup.schemaVersion >= 5) importedProfiles(backup.profiles) else null
        val profiles = incoming ?: current.profiles
        val listedIds = profiles.map { it.id.value }.toSet()
        val sections = backup.profiles.filter { it.id in listedIds }.distinctBy { it.id }
        applySecrets(backup, listedIds)
        if (incoming != null) {
            current.profiles.filter { it.id.value !in listedIds }.forEach { eraser.erase(it.id) }
        }
        val replaced = sections.map { it.id }.toSet()
        val steamIds = if (backup.schemaVersion < 3) {
            current.steamIds
        } else {
            (if (incoming != null) emptyMap() else current.steamIds.filterKeys { it !in replaced }) +
                sections.mapNotNull { p -> p.steamId?.let(::parseSteamId)?.let { p.id to it } }
        }
        val gameHost = if (backup.schemaVersion < 3) current.gameHost else backup.integrations.gameHost ?: current.gameHost
        val youtubeChannels = if (backup.schemaVersion < 4) {
            current.youtubeChannels
        } else {
            (if (incoming != null) emptyMap() else current.youtubeChannels.filterKeys { it !in replaced }) +
                sections.associate { it.id to sanitizeChannels(it.youtubeChannels) }.filterValues { it.isNotEmpty() }
        }
        val youtubeAccountChannels = if (backup.schemaVersion < 6) {
            null
        } else {
            (if (incoming != null) emptyMap() else current.youtubeAccountChannels.filterKeys { it !in replaced }) +
                sections.associate { it.id to sanitizeChannels(it.youtubeAccountChannels) }.filterValues { it.isNotEmpty() }
        }
        val pickerRule = incoming?.let {
            PickerRule.entries.firstOrNull { it.name == backup.launcher.pickerRule } ?: PickerRule.AFTER_30_MIN
        }
        with(backup.launcher) {
            settings.replaceAll(
                location, unit, lowEffects, appsOrder, backup.integrations.plex, steamIds, gameHost, youtubeChannels,
                incoming, pickerRule, uiSounds, navigationSounds, youtubeAccountChannels,
                showToasts = showToasts,
                statusBar = statusBar,
                builtInPlexPlayer = builtInPlexPlayer,
                recentPortraits = recentPortraits,
                streaming = streaming,
                tvSyncEnabled = tvSyncEnabled,
                uiScale = uiScale,
                screenSize = screenSize,
                autoUiScale = autoUiScale,
                autoScreenSize = autoScreenSize,
                noticeFamilies = NoticeFamily.entries.toSet() - decodeMutedFamilies(mutedNotices.joinToString(",")),
            )
        }
        backup.launcher.lockedAreas?.let { names ->
            val allowed = sections.filter { it.canChangeSettings }.mapTo(mutableSetOf()) { ProfileId(it.id) }
            settings.replaceLocks(SettingsLocks(decodeLockedAreas(names.joinToString(",")), allowed))
        }
        backup.steamArtPins?.let { artPins.replacePins(it) }
        val replacedSections = if (incoming != null) {
            profiles.map { p -> sections.firstOrNull { it.id == p.id.value } ?: ProfileSection(p.id.value, emptyList()) }
        } else {
            sections
        }
        replacedSections.forEach { profile ->
            appPrefs.replaceProfile(profile.id, profile.apps.map { toPref(profile.id, it) })
            playDefaults.replaceProfile(profile.id, profile.playDefaults.map { it.toEntity(profile.id) })
        }
    }

    private suspend fun applySecrets(backup: BackupFile, listedIds: Set<String>) {
        val section = backup.secrets ?: return
        settings.setPlexServer(null)
        secrets.setPlex(section.toPlexSecrets())
        if (backup.schemaVersion >= 3) secrets.setSteamApiKey(section.steamApiKey?.let(::parseSteamApiKey))
        if (backup.schemaVersion >= 5) {
            secrets.updatePlexProfileTokens { section.plexProfileTokens.filterKeys { it in listedIds } }
        }
        if (backup.schemaVersion >= 6) {
            secrets.setYouTubeClient(section.youtubeOAuthClient?.takeIf { it.clientId.isNotBlank() && it.clientSecret.isNotBlank() })
            secrets.updateYouTubeAccounts { section.youtubeAccounts.filterKeys { it in listedIds } }
        }
    }

    private suspend fun secretsSection(listedIds: Set<String>): SecretsSection {
        val plex = secrets.plex.first()
        return SecretsSection(
            plex?.accountToken,
            plex?.serverToken,
            secrets.steamApiKey.first()?.value,
            secrets.plexProfileTokens.first().filterKeys { it in listedIds },
            secrets.youtubeClient.first(),
            secrets.youtubeAccounts.first().filterKeys { it in listedIds },
        )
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
