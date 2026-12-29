package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

private const val CONDITIONS = "apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_direction_10m"

class OpenMeteoClient(
    private val http: OkHttpClient,
    private val forecastBase: HttpUrl = "https://api.open-meteo.com/".toHttpUrl(),
    private val geocodingBase: HttpUrl = "https://geocoding-api.open-meteo.com/".toHttpUrl(),
    private val clock: () -> Long,
) : WeatherClient {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun forecast(location: GeoLocation, unit: TemperatureUnit): Forecast {
        val url = forecastBase.newBuilder()
            .addPathSegments("v1/forecast")
            .addQueryParameter("latitude", location.latitude.toString())
            .addQueryParameter("longitude", location.longitude.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day,$CONDITIONS")
            .addQueryParameter("hourly", "temperature_2m,weather_code,precipitation_probability,is_day,$CONDITIONS")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset")
            .addQueryParameter("temperature_unit", unit.apiValue)
            .addQueryParameter("wind_speed_unit", if (unit == TemperatureUnit.FAHRENHEIT) "mph" else "kmh")
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "10")
            .build()
        return get(url, ForecastDto.serializer()).toForecast(clock(), location, unit)
    }

    override suspend fun searchPlaces(query: String): List<GeoLocation> {
        val url = geocodingBase.newBuilder()
            .addPathSegments("v1/search")
            .addQueryParameter("name", query)
            .addQueryParameter("count", "8")
            .addQueryParameter("language", "en")
            .addQueryParameter("format", "json")
            .build()
        return get(url, SearchDto.serializer()).results.map {
            GeoLocation(it.name, it.admin1, it.country, it.latitude, it.longitude)
        }
    }

    private suspend fun <T> get(url: HttpUrl, serializer: kotlinx.serialization.KSerializer<T>): T =
        withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Open-Meteo returned ${response.code}")
                json.decodeFromString(serializer, response.body.string())
            }
        }
}

@Serializable
private data class SearchDto(val results: List<PlaceDto> = emptyList())

@Serializable
private data class PlaceDto(
    val name: String,
    val admin1: String? = null,
    val country: String? = null,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
private data class ForecastDto(
    @kotlinx.serialization.SerialName("utc_offset_seconds") val utcOffsetSeconds: Int,
    val current: CurrentDto,
    val hourly: HourlyDto,
    val daily: DailyDto,
) {
    fun toForecast(fetchedAt: Long, location: GeoLocation, unit: TemperatureUnit) = Forecast(
        fetchedAt = fetchedAt,
        latitude = location.latitude,
        longitude = location.longitude,
        unit = unit,
        utcOffsetSeconds = utcOffsetSeconds,
        current = CurrentWeather(
            temperature = current.temperature,
            code = current.code,
            isDay = current.isDay == 1,
            conditions = Conditions(current.feelsLike, current.humidity, current.windSpeed, current.windDirection),
        ),
        hourly = hourly.time.indices.mapNotNull {
            HourWeather(
                time = hourly.time[it],
                temperature = hourly.temperature.getOrNull(it) ?: return@mapNotNull null,
                code = hourly.code.getOrNull(it) ?: return@mapNotNull null,
                isDay = (hourly.isDay.getOrNull(it) ?: 1) == 1,
                precipitationChance = hourly.precipitation.getOrNull(it),
                conditions = Conditions(
                    feelsLike = hourly.feelsLike.getOrNull(it),
                    humidity = hourly.humidity.getOrNull(it),
                    windSpeed = hourly.windSpeed.getOrNull(it),
                    windDirection = hourly.windDirection.getOrNull(it),
                ),
            )
        },
        daily = daily.time.indices.mapNotNull {
            DayWeather(
                date = daily.time[it],
                code = daily.code.getOrNull(it) ?: return@mapNotNull null,
                max = daily.max.getOrNull(it) ?: return@mapNotNull null,
                min = daily.min.getOrNull(it) ?: return@mapNotNull null,
                precipitationChance = daily.precipitation.getOrNull(it),
                sunrise = daily.sunrise.getOrNull(it),
                sunset = daily.sunset.getOrNull(it),
            )
        },
    )
}

@Serializable
private data class CurrentDto(
    @kotlinx.serialization.SerialName("temperature_2m") val temperature: Double,
    @kotlinx.serialization.SerialName("weather_code") val code: Int,
    @kotlinx.serialization.SerialName("is_day") val isDay: Int,
    @kotlinx.serialization.SerialName("apparent_temperature") val feelsLike: Double? = null,
    @kotlinx.serialization.SerialName("relative_humidity_2m") val humidity: Int? = null,
    @kotlinx.serialization.SerialName("wind_speed_10m") val windSpeed: Double? = null,
    @kotlinx.serialization.SerialName("wind_direction_10m") val windDirection: Int? = null,
)

@Serializable
private data class HourlyDto(
    val time: List<String>,
    @kotlinx.serialization.SerialName("temperature_2m") val temperature: List<Double?>,
    @kotlinx.serialization.SerialName("weather_code") val code: List<Int?>,
    @kotlinx.serialization.SerialName("precipitation_probability") val precipitation: List<Int?> = emptyList(),
    @kotlinx.serialization.SerialName("is_day") val isDay: List<Int?> = emptyList(),
    @kotlinx.serialization.SerialName("apparent_temperature") val feelsLike: List<Double?> = emptyList(),
    @kotlinx.serialization.SerialName("relative_humidity_2m") val humidity: List<Int?> = emptyList(),
    @kotlinx.serialization.SerialName("wind_speed_10m") val windSpeed: List<Double?> = emptyList(),
    @kotlinx.serialization.SerialName("wind_direction_10m") val windDirection: List<Int?> = emptyList(),
)

@Serializable
private data class DailyDto(
    val time: List<String>,
    @kotlinx.serialization.SerialName("weather_code") val code: List<Int?>,
    @kotlinx.serialization.SerialName("temperature_2m_max") val max: List<Double?>,
    @kotlinx.serialization.SerialName("temperature_2m_min") val min: List<Double?>,
    @kotlinx.serialization.SerialName("precipitation_probability_max") val precipitation: List<Int?> = emptyList(),
    val sunrise: List<String?> = emptyList(),
    val sunset: List<String?> = emptyList(),
)
