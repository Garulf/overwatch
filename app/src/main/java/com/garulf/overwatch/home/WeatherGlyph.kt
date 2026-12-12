package com.garulf.overwatch.home

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.weather.WeatherKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WeatherGlyph(kind: WeatherKind, isDay: Boolean, modifier: Modifier = Modifier, colorFilter: ColorFilter? = null) {
    val glyph = glyphFor(kind)
    val vector = remember(glyph, isDay) { weatherVector(glyph, isDay) }
    Image(imageVector = vector, contentDescription = null, colorFilter = colorFilter, modifier = modifier)
}

private enum class Glyph { CLEAR, PARTLY, CLOUD, FOG, DRIZZLE, RAIN, SLEET, SNOW, SHOWERS, THUNDER }

private fun glyphFor(kind: WeatherKind): Glyph = when (kind) {
    WeatherKind.CLEAR, WeatherKind.MOSTLY_CLEAR -> Glyph.CLEAR
    WeatherKind.PARTLY_CLOUDY -> Glyph.PARTLY
    WeatherKind.OVERCAST, WeatherKind.UNKNOWN -> Glyph.CLOUD
    WeatherKind.FOG -> Glyph.FOG
    WeatherKind.DRIZZLE -> Glyph.DRIZZLE
    WeatherKind.RAIN -> Glyph.RAIN
    WeatherKind.FREEZING_DRIZZLE, WeatherKind.FREEZING_RAIN -> Glyph.SLEET
    WeatherKind.SNOW, WeatherKind.SNOW_SHOWERS -> Glyph.SNOW
    WeatherKind.RAIN_SHOWERS -> Glyph.SHOWERS
    WeatherKind.THUNDERSTORM, WeatherKind.THUNDERSTORM_HAIL -> Glyph.THUNDER
}

private val SunYellow = Color(0xFFFFC94A)
private val MoonWhite = Color(0xFFE6E9FF)
private val CloudLight = Color(0xFFE9EEF3)
private val CloudMid = Color(0xFFCFD8E1)
private val CloudDark = Color(0xFF9AA7B4)
private val CloudStorm = Color(0xFFAAB6C2)
private val CloudFront = Color(0xFFDFE6EE)
private val RainBlue = Color(0xFF4FB1F5)
private val BoltYellow = Color(0xFFFFD23F)

private const val CLOUD = "M13 37h23a8.5 8.5 0 0 0 .8-17A11.5 11.5 0 0 0 15 17.6 9.8 9.8 0 0 0 13 37z"
private const val MOON = "M30 8a15 15 0 1 0 11 24A13 13 0 0 1 30 8z"
private const val BOLT = "M24 33l-6 9h5l-3 6 9-10h-5l3-5z"

private fun weatherVector(glyph: Glyph, isDay: Boolean): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 48f, viewportHeight = 48f)
        .apply {
            when (glyph) {
                Glyph.CLEAR -> if (isDay) sun(24f, 24f, 9f) else fill(MOON, MoonWhite)
                Glyph.PARTLY -> {
                    if (isDay) sun(17f, 17f, 7f) else smallMoon()
                    cloud(CloudLight, dy = 6f)
                }
                Glyph.CLOUD -> {
                    group(scaleX = 0.8f, scaleY = 0.8f, translationX = 6f, translationY = -6f) { cloud(CloudDark) }
                    cloud(CloudFront, dy = 3f)
                }
                Glyph.FOG -> {
                    cloud(CloudMid, dy = -6f)
                    stroke("M9 38h30M13 44h24", CloudMid)
                }
                Glyph.DRIZZLE -> {
                    cloud(CloudMid, dy = -5f)
                    listOf(16f, 24f, 32f).forEach { x -> stroke("M$x 39l-1.5 3.5", RainBlue, width = 2.5f) }
                }
                Glyph.RAIN -> {
                    cloud(CloudMid, dy = -5f)
                    rainLines()
                }
                Glyph.SLEET -> {
                    cloud(CloudMid, dy = -5f)
                    stroke("M14 38l-3 7M32 38l-3 7", RainBlue)
                    fill(circle(23f, 42f, 2.6f), Color.White)
                }
                Glyph.SNOW -> {
                    cloud(CloudLight, dy = -5f)
                    listOf(15f to 40f, 24f to 43f, 33f to 40f).forEach { (x, y) -> fill(circle(x, y, 2.6f), Color.White) }
                }
                Glyph.SHOWERS -> {
                    if (isDay) sun(15f, 13f, 6f) else smallMoon()
                    cloud(CloudMid, dy = -3f)
                    rainLines()
                }
                Glyph.THUNDER -> {
                    cloud(CloudStorm, dy = -5f)
                    fill(BOLT, BoltYellow)
                }
            }
        }
        .build()

private fun ImageVector.Builder.cloud(color: Color, dy: Float = 0f) {
    group(translationY = dy) { fill(CLOUD, color) }
}

private fun ImageVector.Builder.smallMoon() {
    group(scaleX = 0.6f, scaleY = 0.6f, translationX = -4f, translationY = -2f) { fill(MOON, MoonWhite) }
}

private fun ImageVector.Builder.rainLines() {
    listOf(14f, 23f, 32f).forEach { x -> stroke("M$x 38l-3 7", RainBlue) }
}

private fun ImageVector.Builder.sun(cx: Float, cy: Float, radius: Float) {
    fill(circle(cx, cy, radius), SunYellow)
    val rays = (0 until 8).joinToString("") { i ->
        val angle = i * PI / 4
        val inner = radius + 3.5
        val outer = radius + 8
        "M${cx + cos(angle) * inner} ${cy + sin(angle) * inner}L${cx + cos(angle) * outer} ${cy + sin(angle) * outer}"
    }
    stroke(rays, SunYellow)
}

internal fun circle(cx: Float, cy: Float, radius: Float): String =
    "M${cx - radius} ${cy}a$radius $radius 0 1 0 ${2 * radius} 0a$radius $radius 0 1 0 ${-2 * radius} 0z"

internal fun ImageVector.Builder.fill(pathData: String, color: Color) {
    addPath(pathData = addPathNodes(pathData), fill = SolidColor(color))
}

internal fun ImageVector.Builder.stroke(pathData: String, color: Color, width: Float = 3f) {
    addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(color),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}
