package com.garulf.overwatch.home

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun rememberMinuteTick(): State<Instant> {
    val now = remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = Instant.now()
            now.value = current
            delay(MILLIS_PER_MINUTE - current.toEpochMilli() % MILLIS_PER_MINUTE)
        }
    }
    return now
}

@Composable
fun Clock(now: Instant, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val formatter = remember(pattern) { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
    Text(
        text = now.atZone(ZoneId.systemDefault()).format(formatter),
        color = OverwatchColors.Text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        modifier = modifier,
    )
}

private const val MILLIS_PER_MINUTE = 60_000L
