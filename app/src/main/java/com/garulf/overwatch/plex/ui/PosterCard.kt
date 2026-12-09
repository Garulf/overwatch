package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.theme.OverwatchColors

const val POSTER_ASPECT = 1.5f
private const val FOCUSED_SCALE = 1.05f

fun posterTag(ratingKey: String) = "poster-$ratingKey"

@Composable
fun PosterCard(
    item: PlexItem,
    width: Dp,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .testTag(posterTag(item.ratingKey))
            .size(width, width * POSTER_ASPECT)
            .scale(if (focused) FOCUSED_SCALE else 1f)
            .focusOutline(focused)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Card)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        AsyncImage(
            model = posterPath(item)?.let { PlexArt(it, PlexArtSizes.POSTER) },
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxHeight().fillMaxWidth(),
        )
        PlexBadge(Modifier.align(Alignment.TopEnd).padding(4.dp))
        if (isWatched(item)) WatchedCheck(Modifier.align(Alignment.TopStart).padding(4.dp))
        ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
    }
}

fun progressOf(item: PlexItem): Float {
    val duration = item.durationMs ?: return 0f
    if (duration <= 0 || item.viewOffsetMs <= 0) return 0f
    return (item.viewOffsetMs.toFloat() / duration).coerceIn(0f, 1f)
}

@Composable
internal fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    if (fraction <= 0f) return
    Box(modifier.fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.55f))) {
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(OverwatchColors.Accent))
    }
}

@Composable
private fun PlexBadge(modifier: Modifier) {
    Text(
        text = "PLEX",
        color = Color(0xFFFFCD5E),
        fontSize = 5.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.1.sp,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
            .padding(horizontal = 3.dp, vertical = 2.dp),
    )
}

@Composable
internal fun WatchedCheck(modifier: Modifier) {
    Box(
        modifier.size(13.dp).background(Color.Black.copy(alpha = 0.72f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "\u2713", color = OverwatchColors.StatGreen, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}
