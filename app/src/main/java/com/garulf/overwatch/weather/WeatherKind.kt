package com.garulf.overwatch.weather

enum class WeatherKind {
    CLEAR, MOSTLY_CLEAR, PARTLY_CLOUDY, OVERCAST, FOG, DRIZZLE, FREEZING_DRIZZLE, RAIN,
    FREEZING_RAIN, SNOW, RAIN_SHOWERS, SNOW_SHOWERS, THUNDERSTORM, THUNDERSTORM_HAIL, UNKNOWN,
}

fun weatherKind(wmoCode: Int): WeatherKind = when (wmoCode) {
    0 -> WeatherKind.CLEAR
    1 -> WeatherKind.MOSTLY_CLEAR
    2 -> WeatherKind.PARTLY_CLOUDY
    3 -> WeatherKind.OVERCAST
    45, 48 -> WeatherKind.FOG
    51, 53, 55 -> WeatherKind.DRIZZLE
    56, 57 -> WeatherKind.FREEZING_DRIZZLE
    61, 63, 65 -> WeatherKind.RAIN
    66, 67 -> WeatherKind.FREEZING_RAIN
    71, 73, 75, 77 -> WeatherKind.SNOW
    80, 81, 82 -> WeatherKind.RAIN_SHOWERS
    85, 86 -> WeatherKind.SNOW_SHOWERS
    95 -> WeatherKind.THUNDERSTORM
    96, 99 -> WeatherKind.THUNDERSTORM_HAIL
    else -> WeatherKind.UNKNOWN
}

fun WeatherKind.label(): String = when (this) {
    WeatherKind.CLEAR -> "Clear"
    WeatherKind.MOSTLY_CLEAR -> "Mostly clear"
    WeatherKind.PARTLY_CLOUDY -> "Partly cloudy"
    WeatherKind.OVERCAST -> "Overcast"
    WeatherKind.FOG -> "Fog"
    WeatherKind.DRIZZLE -> "Drizzle"
    WeatherKind.FREEZING_DRIZZLE -> "Freezing drizzle"
    WeatherKind.RAIN -> "Rain"
    WeatherKind.FREEZING_RAIN -> "Freezing rain"
    WeatherKind.SNOW -> "Snow"
    WeatherKind.RAIN_SHOWERS -> "Rain showers"
    WeatherKind.SNOW_SHOWERS -> "Snow showers"
    WeatherKind.THUNDERSTORM -> "Thunderstorm"
    WeatherKind.THUNDERSTORM_HAIL -> "Thunderstorm with hail"
    WeatherKind.UNKNOWN -> "Unknown"
}
