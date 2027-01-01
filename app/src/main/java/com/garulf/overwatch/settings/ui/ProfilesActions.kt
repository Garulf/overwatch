package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.activity.ActivityActions
import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.plex.requiresPin
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class ProfilesActions(
    val profiles: Flow<List<Profile>>,
    val active: ProfileId,
    val add: suspend (String) -> ProfileChange,
    val rename: suspend (ProfileId, String) -> ProfileChange,
    val setAvatar: (ProfileId, AvatarArt) -> Unit,
    val setAccent: (ProfileId, AccentColor) -> Unit,
    val setPin: suspend (ProfileId, String) -> Unit,
    val removePin: (ProfileId) -> Unit,
    val remove: (ProfileId) -> Unit,
    val checkPin: suspend (ProfileId, String) -> PinCheck,
    val pickerRule: Flow<PickerRule>,
    val setPickerRule: (PickerRule) -> Unit,
    val plexUsers: suspend () -> HomeUsersResult,
    val linkPlex: suspend (ProfileId, PlexHomeUser, String?) -> LinkResult,
    val unlinkPlex: (ProfileId) -> Unit,
    val openAddOnStart: Boolean = false,
    val androidUsers: AndroidProfileActions? = null,
    val returnToPicker: (() -> Unit)? = null,
    val managedSecondary: Boolean = false,
    val locks: Flow<SettingsLocks> = flowOf(SettingsLocks()),
    val setAreaLocked: (SettingsArea, Boolean) -> Unit = { _, _ -> },
    val setCanChangeSettings: (ProfileId, Boolean) -> Unit = { _, _ -> },
    val setCanViewCameras: (ProfileId, Boolean) -> Unit = { _, _ -> },
    val setCanWatchLive: (ProfileId, Boolean) -> Unit = { _, _ -> },
    val pairedTvs: (ProfileId) -> List<String> = { emptyList() },
    val activity: ActivityActions? = null,
    val kidsSession: com.garulf.overwatch.profile.ProfileSession? = null,
    val installed: Flow<List<com.garulf.overwatch.apps.LaunchableApp>?> = flowOf(null),
) {
    fun requiresPlexPin(user: PlexHomeUser) = user.requiresPin(managedSecondary)

    companion object {
        val Unavailable = ProfilesActions(
            profiles = flowOf(listOf(OWNER_SEED)),
            active = OWNER_SEED.id,
            add = { ProfileChange.Invalid("") },
            rename = { _, _ -> ProfileChange.Invalid("") },
            setAvatar = { _, _ -> },
            setAccent = { _, _ -> },
            setPin = { _, _ -> },
            removePin = {},
            remove = {},
            checkPin = { _, _ -> PinCheck.Wrong },
            pickerRule = flowOf(PickerRule.AFTER_30_MIN),
            setPickerRule = {},
            plexUsers = { HomeUsersResult.NotSignedIn },
            linkPlex = { _, _, _ -> LinkResult.NotSignedIn },
            unlinkPlex = {},
        )
    }
}
