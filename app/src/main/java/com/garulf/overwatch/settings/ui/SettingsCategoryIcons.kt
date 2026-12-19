package com.garulf.overwatch.settings.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke

private const val LINE = 2f

private fun lineIcon(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

private fun ImageVector.Builder.line(pathData: String) = stroke(pathData, Color.White, width = LINE)

private val searchIcon = lineIcon {
    line(circle(10.5f, 10.5f, 6.5f))
    line("M15.5 15.5l5 5")
}

private val profilesIcon = lineIcon {
    line(circle(12f, 8f, 3.75f))
    line("M4.5 20.5a7.5 7.5 0 0 1 15 0")
}

private val setupIcon = lineIcon {
    line("M3 6l2 2 3-4M11 6h10M3 12l2 2 3-4M11 12h10M3 18l2 2 3-4M11 18h10")
}

private val healthIcon = lineIcon {
    line("M2 12h5l3-8 4 16 3-8h5")
}

private val homeRowsIcon = lineIcon {
    line("M3.5 5h17v5h-17zM3.5 14h17v5h-17z")
}

private val integrationsIcon = lineIcon {
    line("M10 14l4-4")
    line("M11.5 6.5l1.75-1.75a3.9 3.9 0 0 1 5.5 5.5L17 12")
    line("M12.5 17.5l-1.75 1.75a3.9 3.9 0 0 1-5.5-5.5L7 12")
}

private val displayIcon = lineIcon {
    fill("M2 4h20v14H2zM5 7v8h14V7zM8 18h8l1 3H7z", Color.White)
}

private val appearanceIcon = lineIcon {
    line("M12 3.5a8.5 8.5 0 1 0 0 17c1.4 0 2-0.9 2-1.9 0-1.4-1.2-1.8-1.2-3 0-1 0.8-1.6 1.9-1.6h2.1a3.7 3.7 0 0 0 3.7-3.7C20.5 6.6 16.7 3.5 12 3.5z")
    fill(circle(7.75f, 11f, 1.2f), Color.White)
    fill(circle(10.5f, 7.25f, 1.2f), Color.White)
    fill(circle(15f, 7.75f, 1.2f), Color.White)
}

private val backupIcon = lineIcon {
    line("M4 8.5h16v11H4zM3 4.5h18v4H3z")
    line("M12 11.5v5M9.75 14.25L12 16.5l2.25-2.25")
}

private val deviceIcon = lineIcon {
    line("M3 5h18v12H3z")
    line("M8.5 20.5h7")
}

private val systemIcon = lineIcon {
    line(circle(12f, 12f, 3f))
    line("M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3l-2.1 2.1")
}

private val aboutIcon = lineIcon {
    line(circle(12f, 12f, 8.5f))
    line("M12 11v5.5")
    fill(circle(12f, 7.75f, 1.2f), Color.White)
}

val SettingsCategory.icon: ImageVector
    get() = when (this) {
        SettingsCategory.SEARCH -> searchIcon
        SettingsCategory.PROFILES -> profilesIcon
        SettingsCategory.SETUP -> setupIcon
        SettingsCategory.HEALTH -> healthIcon
        SettingsCategory.HOME_ROWS -> homeRowsIcon
        SettingsCategory.INTEGRATIONS -> integrationsIcon
        SettingsCategory.DISPLAY -> displayIcon
        SettingsCategory.APPEARANCE -> appearanceIcon
        SettingsCategory.NOTIFICATIONS -> bellIcon
        SettingsCategory.BACKUP -> backupIcon
        SettingsCategory.DEVICE -> deviceIcon
        SettingsCategory.SYSTEM -> systemIcon
        SettingsCategory.ABOUT -> aboutIcon
    }
