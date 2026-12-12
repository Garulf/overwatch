package com.garulf.overwatch.profile

import com.garulf.overwatch.data.AppPrefDao
import com.garulf.overwatch.data.LaunchDao
import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlexDao
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore

fun interface ProfileEraser {
    suspend fun erase(id: ProfileId)
}

class RoomProfileEraser(
    private val transaction: suspend (suspend () -> Unit) -> Unit,
    private val appPrefs: AppPrefDao,
    private val launches: LaunchDao,
    private val playDefaults: PlayDefaultDao,
    private val plex: PlexDao,
    private val steam: SteamDao,
    private val settings: SettingsStore,
    private val secrets: SecretStore,
    private val session: ProfileSession,
    private val pruneYouTube: suspend () -> Unit,
    private val signOutOfYouTube: suspend (ProfileId) -> Unit,
) : ProfileEraser {
    override suspend fun erase(id: ProfileId) {
        require(!id.isOwner) { "The owner cannot be erased" }
        transaction {
            appPrefs.deleteProfile(id.value)
            launches.deleteProfile(id.value)
            playDefaults.deleteProfile(id.value)
            plex.deleteProfile(id.value)
            steam.clearProfile(id.value)
        }
        settings.forgetProfile(id)
        secrets.updatePlexProfileTokens { it - id.value }
        session.forget(id)
        signOutOfYouTube(id)
        pruneYouTube()
    }
}
