package com.garulf.overwatch.profile

import com.garulf.overwatch.data.AppPrefDao
import com.garulf.overwatch.data.LaunchDao
import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlexDao
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import kotlinx.coroutines.flow.first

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
    private val revokeYouTube: (String) -> Unit,
    private val forgetActivity: suspend (ProfileId) -> Unit,
    private val forgetWatchLater: suspend (ProfileId) -> Unit,
    private val forgetArtwork: suspend (ProfileId) -> Unit,
    private val forgetGameLists: suspend (ProfileId) -> Unit,
    private val forgetHomeRows: suspend (ProfileId) -> Unit,
    private val forgetRecent: suspend (ProfileId) -> Unit,
    private val forgetRemoteButtons: (ProfileId) -> Unit,
    private val forgetYouTubeActivity: suspend (ProfileId) -> Unit,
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
        forgetActivity(id)
        forgetWatchLater(id)
        forgetArtwork(id)
        forgetGameLists(id)
        forgetHomeRows(id)
        forgetRecent(id)
        forgetRemoteButtons(id)
        forgetYouTubeActivity(id)
        secrets.updatePlexProfileTokens { it - id.value }
        val youtubeToken = secrets.youtubeAccounts.first()[id.value]?.refreshToken
        secrets.updateYouTubeAccounts { it - id.value }
        session.forget(id)
        pruneYouTube()
        youtubeToken?.let(revokeYouTube)
    }
}
