package com.garulf.overwatch.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.ui.theme.OverwatchColors

private val BADGE_SIZE = 18.dp
private val BADGE_INSET = 3.dp
private const val VIEWPORT = 256f
private const val CENTER = VIEWPORT / 2
private const val PLEX_CHEVRON_SCALE = 6f
private val MoonlightGrey = Color(0xFF565C64)
private val PlexYellow = Color(0xFFFFCD5E)

/** The service a capsule's title comes from or plays through. */
enum class Source(val label: String, val icon: ImageVector) {
    MOONLIGHT("Moonlight", moonlightLogo),
    PLEX("Plex", plexLogo),
}

/** The source's logo in the capsule's bottom right corner. */
@Composable
fun BoxScope.SourceBadge(source: Source) {
    Image(
        source.icon,
        contentDescription = source.label,
        modifier = Modifier.align(Alignment.BottomEnd).padding(BADGE_INSET).size(BADGE_SIZE),
    )
}

private fun logo(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = BADGE_SIZE, defaultHeight = BADGE_SIZE, viewportWidth = VIEWPORT, viewportHeight = VIEWPORT)
        .apply(build)
        .build()

/** Geometry and colors from moonlight-qt's app/res/moonlight.svg (GPLv3). */
private val moonlightLogo = logo {
    fill(circle(CENTER, CENTER, CENTER), MoonlightGrey)
    fill(circle(CENTER, CENTER, 96f), Color.White)
    fill(
        "M137.66 132H224V124H137.66L198.71 62.95L193.05 57.29L132 118.34V32H124V118.34L62.95 57.29L57.29 62.95" +
            "L118.34 124H32V132H118.34L57.29 193.05L62.95 198.71L124 137.66V224H132V137.66L193.05 198.71L198.71 193.05Z",
        MoonlightGrey,
    )
}

private val plexLogo = logo {
    fill(circle(CENTER, CENTER, CENTER), OverwatchColors.Deep)
    group(scaleX = PLEX_CHEVRON_SCALE, scaleY = PLEX_CHEVRON_SCALE, translationX = 56f, translationY = 56f) {
        fill("M11.643 0H4.68l7.679 12L4.68 24h6.963l7.677-12z", PlexYellow)
    }
}
