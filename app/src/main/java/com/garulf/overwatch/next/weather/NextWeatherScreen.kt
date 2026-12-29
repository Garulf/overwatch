package com.garulf.overwatch.next.weather

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.stage.daylight
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.quick.CREDIT
import com.garulf.overwatch.quick.CREDIT_URL
import com.garulf.overwatch.quick.updatedAgo
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant

private const val FOCUS_ATTEMPTS = 3
private const val FACTS_PER_LINE = 3
private val NUMBER_SIZE = 60.sp

@Composable
internal fun NextWeatherScreen(weather: WeatherState, onOpenSettings: () -> Unit) {
    val now by rememberMinuteTick()
    NextWeatherPage(weather, now, onOpenSettings)
}

@Composable
internal fun NextWeatherPage(weather: WeatherState, now: Instant, onOpenSettings: () -> Unit) {
    NextScreen {
        val forecast = weather.forecast
        val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
        val time = now.toEpochMilli()
        val hours = remember(forecast, now, is24Hour) { forecast?.let { hourMoments(it, time, is24Hour) }.orEmpty() }
        val days = remember(forecast, now, is24Hour) { forecast?.let { dayMoments(it, time, is24Hour) }.orEmpty() }
        val start = remember { FocusRequester() }
        var focusedKey by remember { mutableStateOf<String?>(null) }
        val moments = hours + days
        val shown = moments.firstOrNull { it.key == focusedKey } ?: moments.firstOrNull()

        LaunchedEffect(moments.isEmpty()) {
            repeat(FOCUS_ATTEMPTS) {
                withFrameNanos {}
                if (start.requestFocusIfAttached()) return@LaunchedEffect
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .weatherLight(shown)
                .focusProperties { onEnter = { if (!start.requestFocusIfAttached()) cancelFocusChange() } }
                .focusGroup(),
        ) {
            if (forecast != null && shown != null) {
                Column(Modifier.fillMaxSize().padding(top = 80.dp)) {
                    Outlook(shown, forecast)
                    if (hours.isNotEmpty()) WeatherStrip("Hourly", hours, StripShape.HOURS, { focusedKey = it.key }, first = start)
                    Spacer(Modifier.height(8.dp))
                    if (days.isNotEmpty()) {
                        WeatherStrip(
                            title = "Forecast",
                            moments = days,
                            shape = StripShape.DAYS,
                            onFocused = { focusedKey = it.key },
                            first = if (hours.isEmpty()) start else remember { FocusRequester() },
                            note = "${updatedAgo(forecast.fetchedAt, time)}   $CREDIT, $CREDIT_URL",
                        )
                    }
                }
            } else if (weather.loaded) {
                NoForecast(weather, onOpenSettings, Modifier.focusRequester(start))
            }
            Header(weather.location?.name ?: "Weather", now)
        }
    }
}

@Composable
private fun Header(place: String, now: Instant) {
    Row(
        Modifier.fillMaxWidth().padding(start = SAFE_X, end = SAFE_X, top = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            place,
            style = NextType.title.copy(color = LocalNextTokens.current.screen),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        NextClock(now)
    }
}

@Composable
private fun Outlook(moment: WeatherMoment, forecast: Forecast) {
    val tokens = LocalNextTokens.current
    val unit = forecast.unit.symbol
    Row(Modifier.fillMaxWidth().padding(horizontal = SAFE_X).height(85.dp)) {
        Row(Modifier.width(280.dp).height(70.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            NextIcon(moment.glyph, tokens.screen, Modifier.padding(end = 12.dp), size = 44.dp)
            BasicText("${moment.temperature}", style = NextType.hero.copy(color = tokens.screen, fontSize = NUMBER_SIZE, lineHeight = NUMBER_SIZE))
            BasicText(
                if (moment.low == null) unit else "/ ${moment.low}$unit",
                style = NextType.page.copy(color = tokens.dim),
                modifier = Modifier.align(if (moment.low == null) Alignment.Top else Alignment.CenterVertically).padding(top = 6.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(moment.outlook, style = NextType.row.copy(color = tokens.screen), maxLines = 1, modifier = Modifier.alignByBaseline())
                if (moment.spokenTime != NOW_LABEL) {
                    BasicText(moment.spokenTime, style = NextType.action.copy(color = tokens.dim), maxLines = 1, modifier = Modifier.alignByBaseline())
                }
            }
            moment.facts.chunked(FACTS_PER_LINE).forEach { FactsLine(it) }
        }
    }
}

@Composable
private fun FactsLine(facts: List<WeatherFact>) {
    val tokens = LocalNextTokens.current
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        facts.forEach { fact ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(fact.label, style = NextType.action.copy(color = tokens.dim), maxLines = 1)
                BasicText(fact.value, style = NextType.action.copy(color = tokens.screen), maxLines = 1)
            }
        }
    }
}

@Composable
private fun NoForecast(weather: WeatherState, onOpenSettings: () -> Unit, pill: Modifier) {
    val tokens = LocalNextTokens.current
    val unset = weather.location == null
    Column(
        Modifier.fillMaxSize().padding(horizontal = SAFE_X),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            if (unset) "No location is set yet" else "No forecast right now",
            style = NextType.title.copy(color = tokens.screen, textAlign = TextAlign.Center),
        )
        BasicText(
            if (unset) "Set your location in Settings to see the weather here." else "Overwatch will try again on its own.",
            style = NextType.item.copy(color = tokens.dim, textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = 9.dp, bottom = 20.dp),
        )
        NextPill("Weather settings", onOpenSettings, pill)
    }
}

@Composable
private fun Modifier.weatherLight(moment: WeatherMoment?): Modifier {
    val tokens = LocalNextTokens.current
    val sky = moment?.light ?: Color(0xFF2B3040)
    val light by animateColorAsState(if (tokens.light) sky.daylight() else sky, NextMotion.scroll(LocalLowEffects.current), label = "weatherLight")
    return background(tokens.room).drawBehind {
        listOf(Offset(size.width, 0f), Offset(0f, size.height)).forEach { corner ->
            drawRect(Brush.radialGradient(listOf(light, light.copy(alpha = 0f)), corner, size.width * 0.6f))
        }
    }
}

private val WeatherMoment.light: Color
    get() = when (kind) {
        WeatherKind.CLEAR, WeatherKind.MOSTLY_CLEAR -> if (isDay) Color(0xFF7A5A24) else Color(0xFF2A3160)
        WeatherKind.PARTLY_CLOUDY -> if (isDay) Color(0xFF55513F) else Color(0xFF2F3553)
        WeatherKind.OVERCAST, WeatherKind.UNKNOWN -> Color(0xFF414857)
        WeatherKind.FOG -> Color(0xFF4A4D55)
        WeatherKind.DRIZZLE, WeatherKind.FREEZING_DRIZZLE, WeatherKind.RAIN, WeatherKind.FREEZING_RAIN,
        WeatherKind.RAIN_SHOWERS -> Color(0xFF274A68)
        WeatherKind.SNOW, WeatherKind.SNOW_SHOWERS -> Color(0xFF566A80)
        WeatherKind.THUNDERSTORM, WeatherKind.THUNDERSTORM_HAIL -> Color(0xFF45366A)
    }
