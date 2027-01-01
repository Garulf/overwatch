package com.garulf.overwatch.next.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.R
import com.garulf.overwatch.weather.WeatherKind

private val Phosphor = FontFamily(Font(R.font.phosphor_bold))
private val PhosphorFill = FontFamily(Font(R.font.phosphor_fill))

internal enum class NextGlyph(private val codepoint: Int) {
    SEARCH(0xE30C),
    SETTINGS(0xE270),
    BELL(0xE0CE),
    UPDATE(0xE036),
    WARNING(0xE4E0),
    APPS(0xE464),
    MOVIES(0xE792),
    TV_SHOWS(0xE754),
    GAMES(0xE26E),
    YOUTUBE(0xE4FC),
    LIVE_TV(0xE740),
    MUSIC(0xE340),
    SHUFFLE(0xE422),
    SPEAKER(0xE44A),
    CAMERAS(0xE4DA),
    ALL_APPS(0xE1FC),
    HOUSEHOLD(0xE4D6),
    BROWSE(0xE466),
    SORT(0xE444),
    FILTER(0xE268),
    LIST(0xE2F2),
    MORE(0xE1FE),
    CHECK(0xE182),
    CARET_RIGHT(0xE13A),
    CARET_DOWN(0xE136),
    PLAY(0xE3D0),
    CLOSE(0xE4F6),
    POWER(0xE3DA),
    TIMER(0xE492),
    DROP(0xE210),
    WIND(0xE5D2),
    SUN_HORIZON(0xE5B6),
    SUN(0xE472),
    MOON(0xE330),
    CLOUD(0xE1AA),
    CLOUD_SUN(0xE540),
    CLOUD_MOON(0xE53E),
    CLOUD_RAIN(0xE1B4),
    CLOUD_SNOW(0xE1B8),
    CLOUD_FOG(0xE53C),
    CLOUD_LIGHTNING(0xE1B2),
    HOUSE(0xE2C2),
    SLIDERS(0xE434),
    PAUSE(0xE39E),
    RESTART(0xE038),
    STOP(0xE46C),
    SKIP_BACK(0xE5A4),
    SKIP_FORWARD(0xE5A6),
    SUBTITLES(0xE1A4),
    BOOKMARK(0xE0EA),
    MORE_VERTICAL(0xE206),
    LOCK(0xE2FA),
    PLUS(0xE3D4),
    BACKSPACE(0xE0AE),
    WIFI(0xE4EA),
    ETHERNET(0xEDDE);

    val text = String(Character.toChars(codepoint))
}

internal fun weatherGlyph(kind: WeatherKind, isDay: Boolean): NextGlyph = when (kind) {
    WeatherKind.CLEAR, WeatherKind.MOSTLY_CLEAR -> if (isDay) NextGlyph.SUN else NextGlyph.MOON
    WeatherKind.PARTLY_CLOUDY -> if (isDay) NextGlyph.CLOUD_SUN else NextGlyph.CLOUD_MOON
    WeatherKind.OVERCAST, WeatherKind.UNKNOWN -> NextGlyph.CLOUD
    WeatherKind.FOG -> NextGlyph.CLOUD_FOG
    WeatherKind.DRIZZLE, WeatherKind.FREEZING_DRIZZLE, WeatherKind.RAIN, WeatherKind.FREEZING_RAIN,
    WeatherKind.RAIN_SHOWERS -> NextGlyph.CLOUD_RAIN
    WeatherKind.SNOW, WeatherKind.SNOW_SHOWERS -> NextGlyph.CLOUD_SNOW
    WeatherKind.THUNDERSTORM, WeatherKind.THUNDERSTORM_HAIL -> NextGlyph.CLOUD_LIGHTNING
}

@Composable
internal fun NextIcon(
    glyph: NextGlyph,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    description: String? = null,
    filled: Boolean = false,
) {
    val textSize = with(LocalDensity.current) { size.toSp() }
    Box(
        modifier.size(size).clearAndSetSemantics { if (description != null) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = glyph.text,
            style = TextStyle(
                color = color,
                fontFamily = if (filled) PhosphorFill else Phosphor,
                fontSize = textSize,
                lineHeight = textSize,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
        )
    }
}
