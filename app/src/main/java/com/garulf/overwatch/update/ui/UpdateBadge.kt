package com.garulf.overwatch.update.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.shell.settingsGear

const val UPDATE_BADGE_TAG = "update-badge"
const val UPDATE_AVAILABLE = "Update Available"
private const val GEAR_SCALE = 0.8f

private fun icon24(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

private val badgeGear = icon24 {
    group(scaleX = GEAR_SCALE, scaleY = GEAR_SCALE) { settingsGear() }
}

private val badgeMark = icon24 {
    fill("M18.7 10.5h2.8l-.45 8h-1.9zM20.1 19.9a1.6 1.6 0 1 1 0 3.2a1.6 1.6 0 0 1 0-3.2z", WarningYellow)
}

/** Steam's gear with a yellow "!": the gear takes [tint], the mark stays yellow. */
@Composable
fun UpdateBadgeIcon(tint: Color, modifier: Modifier = Modifier, description: String? = null) {
    val described = if (description == null) modifier else modifier.semantics { contentDescription = description }
    Box(described) {
        Image(badgeGear, contentDescription = null, modifier = Modifier.matchParentSize(), colorFilter = ColorFilter.tint(tint))
        Image(badgeMark, contentDescription = null, modifier = Modifier.matchParentSize().testTag(UPDATE_BADGE_TAG))
    }
}
