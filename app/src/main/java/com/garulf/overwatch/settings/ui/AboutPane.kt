package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import com.garulf.overwatch.BuildConfig

private const val WEATHER_CREDIT_URL = "https://open-meteo.com/"

@Composable
internal fun AboutPane() {
    InfoRow("Overwatch", "Version ${BuildConfig.VERSION_NAME}")
    InfoRow("Weather data by Open-Meteo", WEATHER_CREDIT_URL)
}
