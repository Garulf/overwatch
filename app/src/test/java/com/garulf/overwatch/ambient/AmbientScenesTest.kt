package com.garulf.overwatch.ambient

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaPanelState
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientScenesTest {
    private val other = ProfileId("other")

    @Test
    fun playbackAndLeavingTheForegroundStopEvenAnUnlockedDream() {
        assertEquals(AmbientMode.EXIT, ambientMode(playing = true, interactive = true, foreground = true, unlocked = true))
        assertEquals(AmbientMode.EXIT, ambientMode(playing = false, interactive = false, foreground = true, unlocked = true))
        assertEquals(AmbientMode.EXIT, ambientMode(playing = false, interactive = true, foreground = false, unlocked = true))
        assertEquals(AmbientMode.CLOCK, ambientMode(playing = false, interactive = true, foreground = true, unlocked = false))
    }

    @Test
    fun privateScenesRequireTheSameActiveAndUnlockedViewer() {
        val mode = ambientMode(playing = false, interactive = true, foreground = true, unlocked = true)
        assertEquals(OWNER_PROFILE, ambientViewer(OWNER_PROFILE, OWNER_PROFILE, mode, switching = false))
        assertNull(ambientViewer(OWNER_PROFILE, null, mode, switching = false))
        assertNull(ambientViewer(other, OWNER_PROFILE, mode, switching = false))
        assertNull(ambientViewer(other, other, mode, switching = true))
        assertNull(ambientViewer(other, other, AmbientMode.CLOCK, switching = false))
        assertNull(ambientViewer(other, other, AmbientMode.EXIT, switching = false))
    }

    @Test
    fun optionsStayLocalToTheProfileAndLowEffectsOverridesMotion() {
        val prefs = preferencesOf(
            booleanPreferencesKey("home_other") to true,
            booleanPreferencesKey("weather_other") to false,
            intPreferencesKey("seconds_other") to 30,
            intPreferencesKey("seconds_owner") to -1,
        )
        val owner = AmbientPreferences(OWNER_PROFILE).read(prefs)
        assertEquals(AmbientOptions(), owner)
        assertFalse(owner.home)
        assertTrue(owner.animate(lowEffects = false))
        assertFalse(owner.animate(lowEffects = true))
        assertFalse(owner.copy(motion = false).animate(lowEffects = false))
        assertEquals(AmbientOptions(home = true, weather = false, seconds = 30), AmbientPreferences(other).read(prefs))
    }

    @Test
    fun episodesShareOneShowBackdropAndNeverUseASpoilerStillOrPoster() {
        val episode = plexItem("1", PlexKind.EPISODE).copy(
            grandparentArt = "/show", grandparentTitle = "Show", art = "/spoiler", year = 2026,
        )
        val items = listOf(
            episode, episode.copy(ratingKey = "2"), episode.copy(grandparentArt = null),
            plexItem("3").copy(thumb = "/portrait"), plexItem("4").copy(art = "/movie", year = 1998),
        )
        assertEquals(
            listOf(
                AmbientArt("/show", AmbientPanel("PLEX", "Show", "TV show")),
                AmbientArt("/movie", AmbientPanel("PLEX", "Title 4", "Movie  ·  1998")),
            ),
            ambientArt(items),
        )
    }

    @Test
    fun weatherUsesTheLocalDayAndSkipsStaleOrMismatchedForecasts() {
        val unit = TemperatureUnit.FAHRENHEIT
        val location = GeoLocation("Chicago", null, null, 41.88, -87.63)
        val forecast = Forecast(
            0, location.latitude, location.longitude, unit, -6 * 3600, CurrentWeather(28.4, 71, false),
            emptyList(), listOf(DayWeather("1969-12-31", 71, 30.0, 18.0)),
        )
        val state = WeatherState(location, forecast, unit)
        assertEquals(
            AmbientPanel("WEATHER", "28°F  Snow", "Chicago  ·  High 30°   Low 18°", WeatherKind.SNOW, false),
            weatherPanel(state, 0),
        )
        assertNull(weatherPanel(state.copy(unit = TemperatureUnit.CELSIUS), 0))
        assertNull(weatherPanel(state.copy(location = null), 0))
        assertNull(weatherPanel(state, 4 * 60 * 60_000L))
    }

    @Test
    fun onlyAvailableFavoriteDevicesAreShown() {
        val lamp = HaEntity("light.lamp", "Lamp", "Den", HaKind.LIGHT, on = true, level = 30)
        val blind = HaEntity("cover.blind", "Blind", "Den", HaKind.COVER)
        val scene = HaEntity("scene.sleep", "Sleep", "Den", HaKind.SCENE)
        val state = HaPanelState(favorites = listOf(lamp, blind, scene, lamp.copy(available = false)))
        assertEquals(
            listOf(
                AmbientPanel("HOME ASSISTANT", "Lamp", "Den  ·  On  ·  30%"),
                AmbientPanel("HOME ASSISTANT", "Blind", "Den  ·  Closed"),
            ),
            favoritePanels(state),
        )
        assertTrue(favoritePanels(state.copy(error = "Disconnected")).isEmpty())
        assertTrue(favoritePanels(state.copy(loading = true)).isEmpty())
    }

    @Test
    fun rotationSkipsMissingSourcesAndAdvancesFavoritesOncePerLoop() {
        val art = AmbientPanel("PLEX", "Movie", "")
        val weather = AmbientPanel("WEATHER", "Clear", "")
        val lamp = AmbientPanel("HOME ASSISTANT", "Lamp", "")
        val fan = AmbientPanel("HOME ASSISTANT", "Fan", "")
        val favorites = listOf(lamp, fan)
        assertEquals(
            listOf(art, weather, lamp, art, weather, fan),
            (0..5).map { ambientPanel(it, art, weather, favorites) },
        )
        assertEquals(fan, ambientPanel(1, null, null, favorites))
        assertEquals(weather, ambientPanel(3, null, weather, emptyList()))
        assertNull(ambientPanel(10, null, null, emptyList()))
    }
}
