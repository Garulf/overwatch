package com.garulf.overwatch.settings

import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.stream.StreamingSettings
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data class GeoLocation(
    val name: String,
    val region: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
)

enum class TemperatureUnit(val apiValue: String) {
    FAHRENHEIT("fahrenheit"),
    CELSIUS("celsius"),
}

private val fahrenheitCountries = setOf("US", "LR", "MM")

fun defaultUnitFor(locale: Locale): TemperatureUnit =
    if (locale.country in fahrenheitCountries) TemperatureUnit.FAHRENHEIT else TemperatureUnit.CELSIUS

/** Which of the launcher's two looks this TV draws. */
enum class InterfaceStyle(val label: String) {
    BIG_PICTURE("Big Picture"),
    NEXT("Next"),
}

/** Whether Next draws on a dark page or a light one. */
enum class ColorMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SUN("Light by Day"),
}

@Serializable
data class DisplaySettings(
    val uiScale: Int = 100,
    val screenSize: Int = 100,
    val autoUiScale: Boolean = true,
    val autoScreenSize: Boolean = true,
    val interfaceStyle: InterfaceStyle = InterfaceStyle.BIG_PICTURE,
    val colorMode: ColorMode = ColorMode.DARK,
    val featuredRow: Boolean = false,
) {
    val uiFactor: Float get() = if (autoUiScale) 1f else uiScale / 100f
    val screenFraction: Float get() = if (autoScreenSize) 1f else screenSize / 100f

    companion object {
        val uiScales = (90..110 step 5).toList()
        val screenSizes = (90..100 step 2).toList()
    }
}

data class LauncherSettings(
    val location: GeoLocation?,
    val unit: TemperatureUnit,
    val lowEffects: Boolean,
    val appsOrder: AppOrder = AppOrder.A_TO_Z,
    val plexServer: PlexServerConfig? = null,
    val steamIds: Map<String, String> = emptyMap(),
    val gameHost: GameHostConfig? = null,
    val youtubeChannels: Map<String, List<String>> = emptyMap(),
    val profiles: List<Profile> = listOf(OWNER_SEED),
    val pickerRule: PickerRule = PickerRule.AFTER_30_MIN,
    val uiSounds: Boolean = true,
    val navigationSounds: Boolean = true,
    val youtubeAccountChannels: Map<String, List<String>> = emptyMap(),
    val showToasts: Boolean = true,
    val noticeFamilies: Set<NoticeFamily> = NoticeFamily.entries.toSet(),
    val statusBar: StatusSettings = StatusSettings(),
    val display: DisplaySettings = DisplaySettings(),
    val builtInPlexPlayer: Boolean = false,
    val liveTv: Boolean = false,
    val liveFree: Boolean = true,
    val liveTuner: Boolean = true,
    val liveChangeOnRest: Boolean = false,
    val recentPortraits: Boolean = false,
    val locks: SettingsLocks = SettingsLocks(),
    val streaming: StreamingSettings = StreamingSettings(),
)

fun GeoLocation.displayLabel(): String =
    listOfNotNull(name, region, country).distinct().joinToString(", ")
