package com.garulf.overwatch.next.ui

import android.text.format.DateFormat
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun NextClock(now: Instant, modifier: Modifier = Modifier) {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val formatter = remember(pattern) { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
    BasicText(
        now.atZone(ZoneId.systemDefault()).format(formatter),
        style = NextType.clock.copy(color = LocalNextTokens.current.screen),
        maxLines = 1,
        modifier = modifier,
    )
}
