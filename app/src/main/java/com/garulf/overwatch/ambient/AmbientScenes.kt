package com.garulf.overwatch.ambient

import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaPanelState
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.label
import com.garulf.overwatch.weather.localNow
import com.garulf.overwatch.weather.matches
import com.garulf.overwatch.weather.weatherKind
import kotlin.math.roundToInt

internal enum class AmbientMode { EXIT, CLOCK, PERSONAL }

internal fun ambientMode(playing: Boolean, interactive: Boolean, foreground: Boolean, unlocked: Boolean) = when {
    playing || !interactive || !foreground -> AmbientMode.EXIT
    !unlocked -> AmbientMode.CLOCK
    else -> AmbientMode.PERSONAL
}

internal fun ambientViewer(active: ProfileId?, viewer: ProfileId?, mode: AmbientMode, switching: Boolean): ProfileId? =
    viewer?.takeIf { mode == AmbientMode.PERSONAL && !switching && it == active }

internal data class AmbientPanel(
    val heading: String,
    val title: String,
    val detail: String,
    val weather: WeatherKind? = null,
    val day: Boolean = true,
)

internal data class AmbientArt(val path: String, val panel: AmbientPanel)

internal fun ambientArt(items: List<PlexItem>): List<AmbientArt> = items.mapNotNull { item ->
    val series = item.kind == PlexKind.EPISODE
    val path = (if (series) item.grandparentArt else item.art)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val title = when (item.kind) {
        PlexKind.EPISODE -> item.grandparentTitle
        PlexKind.SEASON -> item.parentTitle
        else -> item.title
    }?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val kind = if (item.kind == PlexKind.MOVIE) "Movie" else "TV show"
    val year = item.year?.takeIf { it > 0 && (item.kind == PlexKind.MOVIE || item.kind == PlexKind.SHOW) }
    AmbientArt(path, AmbientPanel("PLEX", title, listOfNotNull(kind, year).joinToString("  ·  ")))
}.distinctBy { it.path }

internal fun weatherPanel(state: WeatherState, now: Long): AmbientPanel? {
    val location = state.location ?: return null
    val forecast = state.forecast?.takeIf { it.matches(location, state.unit) } ?: return null
    if (now - forecast.fetchedAt > 3 * 60 * 60_000L) return null
    val current = forecast.current
    val kind = weatherKind(current.code)
    val unit = if (state.unit == TemperatureUnit.CELSIUS) "C" else "F"
    val today = forecast.localNow(now).toLocalDate().toString()
    val range = forecast.daily.firstOrNull { it.date == today }?.let {
        "High ${it.max.roundToInt()}°   Low ${it.min.roundToInt()}°"
    }
    return AmbientPanel(
        "WEATHER",
        "${current.temperature.roundToInt()}°$unit  ${kind.label()}",
        listOfNotNull(location.name, range).joinToString("  ·  "),
        kind, current.isDay,
    )
}

internal fun favoritePanels(state: HaPanelState): List<AmbientPanel> {
    if (state.loading || state.error != null) return emptyList()
    return state.favorites.filter { it.available && it.kind != HaKind.SCENE }.map { device ->
        val value = when (device.kind) {
            HaKind.COVER -> if (device.on) "Open" else "Closed"
            else -> if (device.on) "On" else "Off"
        }
        val level = device.level?.takeIf { device.on }?.let { "$it%" }
        AmbientPanel("HOME ASSISTANT", device.name, listOfNotNull(device.room, value, level).joinToString("  ·  "))
    }
}

internal fun ambientPanel(
    step: Int,
    art: AmbientPanel?,
    weather: AmbientPanel?,
    favorites: List<AmbientPanel>,
): AmbientPanel? {
    val panels = listOfNotNull(art, weather)
    if (favorites.isEmpty()) return if (panels.isEmpty()) null else panels[step % panels.size]
    val cycle = panels.size + 1
    return panels.getOrNull(step % cycle) ?: favorites[(step / cycle) % favorites.size]
}
