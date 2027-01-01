package com.garulf.overwatch.backup

import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.decodeColorMode
import com.garulf.overwatch.settings.decodeInterfaceStyle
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
import com.garulf.overwatch.remote.RemoteBindingStore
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

class BackupService internal constructor(
    private val settings: SettingsStore,
    private val secrets: SecretStore,
    private val appPrefs: AppPrefStore,
    private val playDefaults: PlayDefaultStore,
    private val eraser: ProfileEraser,
    private val deviceName: () -> String,
    private val clock: () -> Instant,
    private val artPins: SteamArtPinStore = NoSteamArtPins,
    private val remotes: RemoteBindingStore? = null,
) {
    internal val remoteAvailable get() = remotes != null

    internal suspend fun settingsForRestore() = settings.settingsForRestore()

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
                liveTv = current.liveTv,
                liveFree = current.liveFree,
                liveTuner = current.liveTuner,
                liveChangeOnRest = current.liveChangeOnRest,
                recentPortraits = current.recentPortraits,
                streaming = current.streaming,
                uiScale = current.display.uiScale,
                screenSize = current.display.screenSize,
                autoUiScale = current.display.autoUiScale,
                autoScreenSize = current.display.autoScreenSize,
                interfaceStyle = current.display.interfaceStyle.name,
                colorMode = current.display.colorMode.name,
                featuredRow = current.display.featuredRow,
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
                    canViewCameras = profile.id in current.locks.cameraViewers,
                    canWatchLive = profile.id in current.locks.liveViewers,
                )
            },
            integrations = IntegrationsSection(current.plexServer, current.gameHost),
            secrets = if (includeSecrets) secretsSection(listed) else null,
            steamArtPins = artPins.pins(),
            remote = remotes?.snapshot()?.let { buttons ->
                RemoteSection(buttons.copy(overrides = buttons.overrides.filterKeys { it in listed && it != OWNER_PROFILE.value }))
            },
        )
    }

    internal suspend fun apply(
        backup: BackupFile,
        selection: RestoreSelection = RestoreSelection.Full,
        profileImportAllowed: Boolean = true,
        personalOnly: String? = null,
    ) {
        val full = selection == RestoreSelection.Full
        val current = settings.settings.first()
        val replaceProfiles = full && backup.schemaVersion >= 5
        val profiles = if (replaceProfiles) importedProfiles(backup.profiles) else current.profiles
        val listedIds = profiles.map { it.id.value }.toSet()
        val sections = backup.profiles.filter {
            profileImportAllowed && it.id in listedIds && (personalOnly == null || it.id == personalOnly)
        }.distinctBy { it.id }
        val replaced = sections.map { it.id }.toSet()
        if (full) applySecrets(backup, listedIds)
        if (replaceProfiles) {
            current.profiles.filter { it.id.value !in listedIds }.forEach { eraser.erase(it.id) }
        }
        val incoming = when {
            replaceProfiles -> profiles
            RestoreCategory.PROFILES !in selection || backup.schemaVersion < 5 -> null
            else -> {
                val edits = importedProfiles(sections).associateBy { it.id }
                profiles.map { local ->
                    if (local.id.value !in replaced) local
                    else edits[local.id]?.copy(plexUser = local.plexUser) ?: local
                }
            }
        }
        val pickerRule = incoming?.let {
            PickerRule.entries.firstOrNull { it.name == backup.launcher.pickerRule }
                ?: if (full) PickerRule.AFTER_30_MIN else null
        }
        fun <T> keepUnmatched(values: Map<String, T>) =
            if (replaceProfiles) emptyMap() else values.filterKeys { it !in replaced }
        val steamIds = if (!profileImportAllowed || backup.schemaVersion < 3) null else {
            keepUnmatched(current.steamIds) + sections.mapNotNull { p -> p.steamId?.let(::parseSteamId)?.let { p.id to it } }
        }
        val youtubeChannels = if (!profileImportAllowed || backup.schemaVersion < 4) null else {
            keepUnmatched(current.youtubeChannels) +
                sections.associate { it.id to sanitizeChannels(it.youtubeChannels) }.filterValues { it.isNotEmpty() }
        }
        val youtubeAccountChannels = if (!full || backup.schemaVersion < 6) null else {
            keepUnmatched(current.youtubeAccountChannels) +
                sections.associate { it.id to sanitizeChannels(it.youtubeAccountChannels) }.filterValues { it.isNotEmpty() }
        }
        val gameHost = when {
            backup.schemaVersion < 3 -> current.gameHost
            full -> backup.integrations.gameHost ?: current.gameHost
            else -> backup.integrations.gameHost
        }
        with(backup.launcher) {
            settings.replaceAll(
                location, unit, lowEffects, appsOrder, backup.integrations.plex, steamIds, gameHost, youtubeChannels,
                incoming, pickerRule, uiSounds, navigationSounds, youtubeAccountChannels,
                showToasts = showToasts ?: if (full) true else current.showToasts,
                statusBar = statusBar,
                builtInPlexPlayer = builtInPlexPlayer,
                liveTv = liveTv.takeIf { personalOnly == null },
                liveFree = liveFree.takeIf { personalOnly == null },
                liveTuner = liveTuner.takeIf { personalOnly == null },
                liveChangeOnRest = liveChangeOnRest.takeIf { personalOnly == null },
                recentPortraits = recentPortraits,
                streaming = streaming,
                tvSyncEnabled = tvSyncEnabled,
                uiScale = uiScale,
                screenSize = screenSize,
                autoUiScale = autoUiScale,
                autoScreenSize = autoScreenSize,
                interfaceStyle = interfaceStyle?.let(::decodeInterfaceStyle),
                colorMode = colorMode?.let(::decodeColorMode),
                featuredRow = featuredRow,
                noticeFamilies = if (mutedNotices == null && !full) current.noticeFamilies else {
                    NoticeFamily.entries.toSet() - decodeMutedFamilies(mutedNotices.orEmpty().joinToString(","))
                },
                selection = selection,
            )
        }
        if (RestoreCategory.PROFILES in selection) {
            backup.launcher.lockedAreas?.let { names ->
                fun permitted(now: Set<ProfileId>, restored: (ProfileSection) -> Boolean): Set<ProfileId> {
                    val retained = if (full) emptySet() else now.filterNot { it.value in replaced }.toSet()
                    return retained + sections.filter(restored).map { ProfileId(it.id) }
                }
                settings.replaceLocks(
                    SettingsLocks(
                        decodeLockedAreas(names.joinToString(",")),
                        allowed = permitted(current.locks.allowed) { it.canChangeSettings },
                        cameraViewers = permitted(current.locks.cameraViewers) { it.canViewCameras },
                        liveViewers = permitted(current.locks.liveViewers) { it.canWatchLive },
                    ),
                )
            }
        }
        if (RestoreCategory.REMOTE in selection && remotes != null && backup.remote != null) {
            val before = remotes.snapshot()
            val buttons = backup.remote.buttons
            val personal = if (replaceProfiles) listedIds else replaced
            val restored = buttons.overrides.filterKeys { it != OWNER_PROFILE.value && it in personal }
            val retained = if (replaceProfiles) emptyMap() else before.overrides.filterKeys { it !in personal }
            remotes.applySync(before, buttons.copy(overrides = retained + restored))
        }
        if (RestoreCategory.HOME in selection) {
            backup.steamArtPins?.let { artPins.replacePins(it) }
            val replacedSections = if (replaceProfiles) {
                profiles.map { p -> sections.firstOrNull { it.id == p.id.value } ?: ProfileSection(p.id.value, emptyList()) }
            } else {
                sections
            }
            replacedSections.forEach { profile ->
                appPrefs.replaceProfile(profile.id, profile.apps.map { toPref(profile.id, it) })
                playDefaults.replaceProfile(profile.id, profile.playDefaults.map { it.toEntity(profile.id) })
            }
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
