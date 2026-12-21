package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import com.garulf.overwatch.plex.displayItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.CAPSULE_BADGE_INSET
import com.garulf.overwatch.ui.CapsuleBadge
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.watchClick

const val POSTER_ASPECT = 1.5f
private val PlexYellow = Color(0xFFFFCD5E)

fun posterTag(ratingKey: String) = "poster-$ratingKey"

@Composable
fun PosterCard(
    item: PlexItem,
    width: Dp,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    showMissingTitle: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val art = posterPath(item.displayItem())?.let { PlexArt(it, PlexArtSizes.POSTER) }
    var missing by remember(art) { mutableStateOf(art == null) }
    val glow = rememberArtGlow(art, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Box(
        modifier
            .testTag(posterTag(item.ratingKey))
            .size(width, width * POSTER_ASPECT)
            .capsuleFocus(focused, glow)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Card)
            .watchClick(LocalWatchLater.current?.action(item), onClick),
    ) {
        if (showMissingTitle && missing) {
            Text(
                item.title, color = OverwatchColors.Text, fontWeight = FontWeight.Bold,
                fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(8.dp).clearAndSetSemantics {},
            )
        } else {
            AsyncImage(
                model = art,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onError = { if (showMissingTitle) missing = true },
                modifier = Modifier.fillMaxHeight().fillMaxWidth(),
            )
        }
        if (isWatched(item)) WatchedCheck(Modifier.align(Alignment.TopStart).padding(4.dp))
        ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
        if (focused) CapsuleBadge("PLEX", PlexYellow, Modifier.align(Alignment.BottomEnd).padding(CAPSULE_BADGE_INSET))
    }
}

fun progressOf(item: PlexItem): Float {
    val duration = item.durationMs ?: return 0f
    if (duration <= 0 || item.viewOffsetMs <= 0) return 0f
    return (item.viewOffsetMs.toFloat() / duration).coerceIn(0f, 1f)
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
