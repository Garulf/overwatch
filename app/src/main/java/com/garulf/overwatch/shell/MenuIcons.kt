package com.garulf.overwatch.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import kotlin.math.cos
import kotlin.math.sin

private const val LINE = 2f
private const val GEAR_TEETH = 8

private fun lineIcon(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

private fun ImageVector.Builder.line(pathData: String) = stroke(pathData, Color.White, width = LINE)

private val homeIcon = lineIcon {
    line("M3.5 11.5L12 4l8.5 7.5M6 9.5V20h4.5v-5.5h3V20H18V9.5")
}

private val gamesIcon = lineIcon {
    line("M7.5 7.5h9a4.5 4.5 0 0 1 4.5 4.5v1.5a3.5 3.5 0 0 1-6.3 2.1L14 14.5h-4l-.7 1.1A3.5 3.5 0 0 1 3 13.5V12a4.5 4.5 0 0 1 4.5-4.5z")
    line("M7.5 10v3.5M5.75 11.75h3.5")
    fill(circle(15.5f, 10.75f, 1.1f), Color.White)
    fill(circle(17.75f, 13f, 1.1f), Color.White)
}

private val moviesIcon = lineIcon {
    line("M4 5h16v14H4z")
    line("M8 5v14M16 5v14M4 9.5h4M4 14.5h4M16 9.5h4M16 14.5h4")
}

private val tvShowsIcon = lineIcon {
    line("M3.5 7.5h17v11h-17z")
    line("M8.5 3.5L12 7.5l3.5-4M8 21h8")
}

private val youtubeIcon = lineIcon {
    line("M3.5 8a3 3 0 0 1 3-3h11a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3z")
    fill("M10 8.75l5.5 3.25-5.5 3.25z", Color.White)
}

private val liveTvIcon = lineIcon {
    line("M4 10h16v10H4z")
    line("M9 6.5a4.5 4.5 0 0 1 6 0M6.5 4a8 8 0 0 1 11 0")
}

private val musicIcon = lineIcon {
    line("M9 17V5.5l11-2V15")
    line(circle(6.5f, 17f, 2.5f))
    line(circle(17.5f, 15f, 2.5f))
}

private val camerasIcon = lineIcon {
    line("M3 7h12v10H3zM15 11l6-3v8l-6-3")
}

private val appsIcon = lineIcon {
    line("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z")
}

private val householdIcon = lineIcon {
    line(circle(9f, 8f, 3.25f))
    line("M3 20a6 6 0 0 1 12 0")
    line(circle(16.75f, 9f, 2.5f))
    line("M15.5 14.4A4.75 4.75 0 0 1 21 19")
}

private val settingsIcon = lineIcon { settingsGear() }

internal fun ImageVector.Builder.settingsGear() {
    line(circle(12f, 12f, 6f))
    line(circle(12f, 12f, 2.25f))
    val teeth = (0 until GEAR_TEETH).joinToString("") { index ->
        val angle = Math.toRadians(index * 360.0 / GEAR_TEETH)
        val (dx, dy) = cos(angle).toFloat() to sin(angle).toFloat()
        "M${12 + dx * 6f} ${12 + dy * 6f}L${12 + dx * 9f} ${12 + dy * 9f}"
    }
    line(teeth)
}

private val powerIcon = lineIcon {
    line("M12 3.5v8M7.2 6.4a7.5 7.5 0 1 0 9.6 0")
}

val MenuItem.icon: ImageVector
    get() = when (this) {
        MenuItem.HOME -> homeIcon
        MenuItem.GAMES -> gamesIcon
        MenuItem.MOVIES -> moviesIcon
        MenuItem.TV_SHOWS -> tvShowsIcon
        MenuItem.YOUTUBE -> youtubeIcon
        MenuItem.LIVE_TV -> liveTvIcon
        MenuItem.MUSIC -> musicIcon
        MenuItem.CAMERAS -> camerasIcon
        MenuItem.APPS -> appsIcon
        MenuItem.HOUSEHOLD -> householdIcon
        MenuItem.SETTINGS -> settingsIcon
        MenuItem.POWER -> powerIcon
    }
