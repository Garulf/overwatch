package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.theme.OverwatchColors

val SEASON_CARD_WIDTH = 92.dp
private const val FOCUSED_SCALE = 1.04f

fun seasonCardTag(ratingKey: String) = "season-$ratingKey"

/** "8 EPISODES", "3 OF 8 WATCHED" or "WATCHED", from the season's leaf counts. */
fun seasonProgress(season: PlexItem): String? {
    val total = season.leafCount?.takeIf { it > 0 } ?: return null
    val seen = season.viewedLeafCount ?: 0
    return when {
        seen >= total -> "WATCHED"
        seen > 0 -> "$seen OF $total WATCHED"
        total == 1 -> "1 EPISODE"
        else -> "$total EPISODES"
    }
}

private fun seasonFraction(season: PlexItem): Float {
    val total = season.leafCount?.takeIf { it > 0 } ?: return 0f
    return ((season.viewedLeafCount ?: 0).toFloat() / total).coerceIn(0f, 1f)
}

@Composable
fun SeasonCard(
    season: PlexItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val art = remember(season) { posterPath(season)?.let { PlexArt(it, PlexArtSizes.POSTER) } }
    val fraction = seasonFraction(season)
    Column(
        modifier
            .testTag(seasonCardTag(season.ratingKey))
            .width(SEASON_CARD_WIDTH)
            .scale(if (focused) FOCUSED_SCALE else 1f)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(SEASON_CARD_WIDTH, SEASON_CARD_WIDTH * POSTER_ASPECT).focusOutline(focused)) {
            Box(Modifier.fillMaxSize().clip(RectangleShape).background(OverwatchColors.Card)) {
                AsyncImage(
                    model = art,
                    contentDescription = null,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (fraction >= 1f) WatchedCheck(Modifier.align(Alignment.TopStart).padding(4.dp))
                if (fraction > 0f && fraction < 1f) ProgressBar(fraction, Modifier.align(Alignment.BottomStart))
            }
        }
        Text(
            seasonLabel(season),
            color = if (focused) OverwatchColors.Text else OverwatchColors.Soft,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        seasonProgress(season)?.let {
            Text(it, color = OverwatchColors.Muted, fontSize = 7.sp, maxLines = 1)
        }
    }
}
