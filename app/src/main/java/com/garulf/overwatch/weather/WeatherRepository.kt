package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class WeatherState(
    val location: GeoLocation?,
    val forecast: Forecast?,
    val unit: TemperatureUnit,
    val loaded: Boolean = true,
)

private const val HIDE_AFTER_MS = 3 * 60 * 60_000L

class WeatherRepository(
    private val client: WeatherClient,
    private val settings: SettingsStore,
    private val cache: ForecastCache,
    private val clock: () -> Long,
    scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS, loaded = false))
    val state: StateFlow<WeatherState> = _state

    init {
        scope.launch {
            var previous: LauncherSettings? = null
            settings.settings.collect { current ->
                val changed = previous != null &&
                    (previous?.location != current.location || previous?.unit != current.unit)
                previous = current
                if (changed) refreshNow() else publish(current, cachedFor(current))
            }
        }
    }

    suspend fun refreshIfStale(maxAgeMs: Long = 15 * 60_000L) {
        val current = settings.settings.first()
        val cached = cachedFor(current)
        publish(current, cached)
        if (current.location == null) return
        if (cached == null || clock() - cached.fetchedAt > maxAgeMs) fetch(current, cached)
    }

    suspend fun refreshNow() {
        val current = settings.settings.first()
        val cached = cachedFor(current)
        publish(current, cached)
        if (current.location != null) fetch(current, cached)
    }

    private suspend fun fetch(current: LauncherSettings, cached: Forecast?) {
        val location = current.location ?: return
        try {
            val fresh = client.forecast(location, current.unit)
            remembered = fresh
            diskRead = true
            cache.write(fresh)
            publish(current, fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            publish(current, cached)
        }
    }

    private var remembered: Forecast? = null
    private var diskRead = false

    private suspend fun cachedFor(current: LauncherSettings): Forecast? {
        val location = current.location ?: return null
        if (!diskRead) {
            remembered = cache.read()
            diskRead = true
        }
        return remembered?.takeIf { it.matches(location, current.unit) }
    }

    private fun publish(current: LauncherSettings, forecast: Forecast?) {
        val visible = forecast?.takeIf { clock() - it.fetchedAt <= HIDE_AFTER_MS }
        _state.value = WeatherState(current.location, visible, current.unit)
    }
}
