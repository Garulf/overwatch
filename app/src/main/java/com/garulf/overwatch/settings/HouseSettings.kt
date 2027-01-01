package com.garulf.overwatch.settings

import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.stream.StreamingSettings
import kotlinx.serialization.Serializable

/** Only preferences shared by Android users on this TV. Never send accounts or profile permissions. */
@Serializable
internal data class HouseSettings(
    val location: GeoLocation?,
    val unit: TemperatureUnit,
    val appsOrder: AppOrder,
    val gameHostAddress: String?,
    val pickerRule: PickerRule,
    val uiSounds: Boolean,
    val navigationSounds: Boolean,
    val showToasts: Boolean,
    val noticeFamilies: Set<NoticeFamily>,
    val statusBar: StatusSettings,
    val recentPortraits: Boolean,
    val lockedAreas: Set<SettingsArea>,
    val streaming: StreamingSettings,
)

internal fun LauncherSettings.houseSettings() = HouseSettings(
    location, unit, appsOrder, gameHost?.address, pickerRule, uiSounds, navigationSounds, showToasts,
    noticeFamilies, statusBar, recentPortraits, locks.locked, streaming,
)

@Serializable
internal data class MainSettings(
    val display: DisplaySettings,
    val lowEffects: Boolean,
    val plexPlayer: Boolean,
    val tvSyncEnabled: Boolean,
    val house: HouseSettings?,
    val liveFree: Boolean = true,
    val liveTuner: Boolean = true,
    val liveChangeOnRest: Boolean = false,
) {
    constructor(settings: LauncherSettings, tvSyncEnabled: Boolean) : this(
        settings.display, settings.lowEffects, settings.builtInPlexPlayer, tvSyncEnabled, settings.houseSettings(),
        settings.liveFree, settings.liveTuner, settings.liveChangeOnRest,
    )
}
