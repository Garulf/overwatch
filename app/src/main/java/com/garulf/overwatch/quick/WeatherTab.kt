package com.garulf.overwatch.quick

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.WeatherGlyph
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.weatherGlyph
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.HourWeather
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.label
import com.garulf.overwatch.weather.localNow
import com.garulf.overwatch.weather.nextHours
import com.garulf.overwatch.weather.weatherKind
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

internal const val CREDIT = "Weather data by Open-Meteo"
internal const val CREDIT_URL = "https://open-meteo.com/"
private const val HOURS_SHOWN = 6

@Composable
internal fun WeatherTab(weather: WeatherState, now: Long, onOpenSettings: () -> Unit) {
    val location = weather.location
    val forecast = weather.forecast
    when {
        location == null -> NoLocation(onOpenSettings)
        forecast == null -> QuickSection(location.name) { Note("Weather is not available right now.") }
        else -> ForecastView(location.name, forecast, now)
    }
    Credit()
}

@Composable
private fun NoLocation(onOpenSettings: () -> Unit) {
    QuickSection(header = null) {
        Note("No location is set yet.")
        QuickRow("Set your location in Settings", onClick = onOpenSettings)
    }
}

@Composable
private fun ForecastView(place: String, forecast: Forecast, now: Long) {
    QuickSection(place) {
        Column(Modifier.padding(horizontal = QuickInset)) {
            Now(forecast)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val localNow = forecast.localNow(now)
                val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
                nextHours(forecast, localNow, HOURS_SHOWN).forEach { HourCell(it, is24Hour) }
            }
        }
    }
    QuickSection(header = null) {
        upcomingDays(forecast, forecast.localNow(now).toLocalDate()).forEach { DayRow(it) }
        Text(
            updatedAgo(forecast.fetchedAt, now),
            color = OverwatchColors.Muted,
            fontSize = 9.sp,
            modifier = Modifier.padding(start = QuickInset, end = QuickInset, top = 6.dp),
        )
    }
}

@Composable
private fun Now(forecast: Forecast) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val kind = weatherKind(forecast.current.code)
        ForecastGlyph(kind, forecast.current.isDay, 34.dp)
        Column {
            Text("${forecast.current.temperature.roundToInt()}°", color = OverwatchColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(kind.label(), color = OverwatchColors.MenuLabel, fontSize = QuickRowText)
        }
    }
}

@Composable
private fun ForecastGlyph(kind: WeatherKind, isDay: Boolean, size: Dp, modifier: Modifier = Modifier) {
    if (interfaceStyle() == InterfaceStyle.NEXT) NextIcon(weatherGlyph(kind, isDay), LocalNextTokens.current.screen, modifier, size)
    else WeatherGlyph(kind, isDay, modifier.size(size))
}

@Composable
private fun HourCell(hour: HourWeather, is24Hour: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(hourLabel(hour.time, is24Hour), color = OverwatchColors.MenuIcon, fontSize = 9.sp)
        ForecastGlyph(weatherKind(hour.code), hour.isDay, 20.dp, Modifier.padding(vertical = 2.dp))
        Text("${hour.temperature.roundToInt()}°", color = OverwatchColors.MenuLabel, fontSize = QuickRowText)
    }
}

@Composable
private fun DayRow(day: DayWeather) {
    QuickRowFrame {
        val name = LocalDate.parse(day.date).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        Text(name, color = OverwatchColors.MenuLabel, fontSize = QuickRowText, modifier = Modifier.weight(1f))
        ForecastGlyph(weatherKind(day.code), isDay = true, 18.dp)
        Text(
            "${day.max.roundToInt()}° / ${day.min.roundToInt()}°",
            color = OverwatchColors.MenuLabel,
            fontSize = QuickRowText,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        color = OverwatchColors.MenuIdle,
        fontSize = QuickRowText,
        modifier = Modifier.padding(start = QuickInset, end = QuickInset, bottom = 6.dp),
    )
}

@Composable
private fun Credit() {
    Column(Modifier.padding(horizontal = QuickInset)) {
        Text(CREDIT, color = OverwatchColors.Dim, fontSize = 8.sp)
        Text(CREDIT_URL, color = OverwatchColors.Dim, fontSize = 8.sp)
    }
}
