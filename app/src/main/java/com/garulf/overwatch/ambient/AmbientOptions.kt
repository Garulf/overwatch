package com.garulf.overwatch.ambient

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.resetOnCorruption
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class AmbientOptions(
    val plex: Boolean = true,
    val weather: Boolean = true,
    val home: Boolean = false,
    val motion: Boolean = true,
    val seconds: Int = 20,
) {
    fun animate(lowEffects: Boolean) = motion && !lowEffects

    companion object {
        val intervals = listOf(20, 30, 60)
    }
}

private val Context.ambientStore by preferencesDataStore(name = "ambient", corruptionHandler = resetOnCorruption())

internal class AmbientPreferences(profile: ProfileId) {
    private val plex = booleanPreferencesKey("plex_${profile.value}")
    private val weather = booleanPreferencesKey("weather_${profile.value}")
    private val home = booleanPreferencesKey("home_${profile.value}")
    private val motion = booleanPreferencesKey("motion_${profile.value}")
    private val seconds = intPreferencesKey("seconds_${profile.value}")

    fun read(prefs: Preferences): AmbientOptions {
        val defaults = AmbientOptions()
        return AmbientOptions(
            plex = prefs[plex] ?: defaults.plex,
            weather = prefs[weather] ?: defaults.weather,
            home = prefs[home] ?: defaults.home,
            motion = prefs[motion] ?: defaults.motion,
            seconds = prefs[seconds]?.takeIf { it in AmbientOptions.intervals } ?: defaults.seconds,
        )
    }

    fun observe(context: Context) = context.ambientStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)
        .distinctUntilChanged()

    suspend fun edit(context: Context, change: (AmbientOptions) -> AmbientOptions) {
        context.ambientStore.edit { prefs ->
            val next = change(read(prefs))
            prefs[plex] = next.plex
            prefs[weather] = next.weather
            prefs[home] = next.home
            prefs[motion] = next.motion
            prefs[seconds] = next.seconds
        }
    }
}
