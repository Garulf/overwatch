package com.garulf.overwatch.settings

import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.shelf.AppOrder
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

data class LauncherSettings(
    val location: GeoLocation?,
    val unit: TemperatureUnit,
    val lowEffects: Boolean,
    val appsOrder: AppOrder = AppOrder.A_TO_Z,
    val plexServer: PlexServerConfig? = null,
    val steamIds: Map<String, String> = emptyMap(),
    val gameHost: GameHostConfig? = null,
    val youtubeChannels: Map<String, List<String>> = emptyMap(),
)

fun GeoLocation.displayLabel(): String =
    listOfNotNull(name, region, country).distinct().joinToString(", ")
