package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit

interface WeatherClient {
    suspend fun forecast(location: GeoLocation, unit: TemperatureUnit): Forecast
    suspend fun searchPlaces(query: String): List<GeoLocation>
}
