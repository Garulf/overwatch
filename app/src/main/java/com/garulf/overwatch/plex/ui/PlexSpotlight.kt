package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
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
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatStatDuration
import com.garulf.overwatch.plex.play.formatStatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.ui.FlatCrossfade
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

private val Deep = OverwatchColors.Deep
private val LeftShade = Brush.horizontalGradient(
    0f to Deep, 0.22f to Deep.copy(alpha = 0.94f), 0.46f to Deep.copy(alpha = 0.34f), 0.74f to Deep.copy(alpha = 0f),
)
private val BottomShade = Brush.verticalGradient(
    0f to Deep.copy(alpha = 0.48f), 0.2f to Deep.copy(alpha = 0f), 0.65f to Deep.copy(alpha = 0f), 1f to Deep,
)

@Composable
internal fun PlexSpotlight(item: PlexItem, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    val display = item.displayItem()
    val height = (launcherScreenSize().height * 0.36f).coerceAtMost(225.dp)
    BoxWithConstraints(modifier.fillMaxWidth().height(height).background(Deep)) {
        val compact = maxHeight < 165.dp || maxWidth < 760.dp
        SpotlightArt(
            widePath(display), imageLoader,
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.66f).fillMaxHeight(),
        )
        val heading = remember(item) { item.spotlightHeading() }
        val metadata = remember(item) { item.spotlightMetadata() }
        Column(
            Modifier.align(Alignment.CenterStart).fillMaxWidth(if (compact) 0.56f else 0.51f).padding(start = LIBRARY_EDGE),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Spacer(Modifier.size(16.dp, 2.dp).background(LocalAccent.current))
                Text(
                    heading, color = OverwatchColors.Soft, fontWeight = FontWeight.Bold, fontSize = 10.sp,
                    letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                item.title, color = OverwatchColors.Text, fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 25.sp else 32.sp, lineHeight = if (compact) 29.sp else 36.sp,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            if (metadata.isNotEmpty()) {
                Text(
                    metadata, color = OverwatchColors.Soft, fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (!display.summary.isNullOrBlank()) {
                Text(
                    display.summary, color = OverwatchColors.MenuLabel, fontSize = 12.sp, lineHeight = 16.sp,
                    maxLines = if (compact) 2 else 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SpotlightArt(path: String?, imageLoader: ImageLoader, modifier: Modifier) {
    val lowEffects = LocalLowEffects.current
    val art = remember(path, lowEffects) { path?.let { PlexArt(it, if (lowEffects) PlexArtSizes.WIDE else PlexArtSizes.HERO) } }
    var settled by remember { mutableStateOf(art) }
    LaunchedEffect(art) {
        if (art != null && art != settled) delay(120)
        settled = art
    }
    Box(modifier) {
        if (lowEffects) SpotlightImage(settled, imageLoader)
        else FlatCrossfade(settled, durationMillis = 180, modifier = Modifier.fillMaxSize()) { model ->
            SpotlightImage(model, imageLoader)
        }
        Spacer(Modifier.fillMaxSize().background(LeftShade).background(BottomShade))
    }
}

@Composable
private fun SpotlightImage(art: PlexArt?, imageLoader: ImageLoader) {
    if (art == null) return
    AsyncImage(
        model = art, imageLoader = imageLoader, contentDescription = null,
        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
    )
}

internal fun PlexItem.spotlightHeading(): String = when (kind) {
    PlexKind.MOVIE -> "MOVIE"
    PlexKind.SHOW -> "TV SHOW"
    PlexKind.SEASON -> parentTitle?.uppercase() ?: "SEASON"
    PlexKind.EPISODE -> listOfNotNull(
        episodeNumbers(this).joinToString(" ").ifEmpty { null },
        grandparentTitle?.takeIf { it.isNotBlank() }?.uppercase(),
    ).joinToString("  ·  ").ifEmpty { "EPISODE" }
}

internal fun PlexItem.spotlightMetadata(): String = listOfNotNull(
    year?.takeIf { it > 0 }?.toString(),
    when (kind) {
        PlexKind.SHOW, PlexKind.SEASON -> episodeCount()
        else -> if (viewOffsetMs > 0) formatStatTimeLeft(this)?.let { "$it left" } ?: "In progress" else formatStatDuration(durationMs)
    },
    resolution?.takeIf { it.isNotBlank() }?.let { value ->
        val lines = value.lowercase().removeSuffix("p")
        if (lines.toIntOrNull() != null) "${lines}p" else value.uppercase()
    },
    "Watched".takeIf { viewOffsetMs == 0L && isWatched(this) },
).joinToString("  ·  ")

private fun PlexItem.episodeCount(): String? {
    val total = leafCount?.takeIf { it > 0 } ?: return null
    val viewed = viewedLeafCount ?: 0
    val partial = viewed in 1 until total
    val count = if (partial) total - viewed else total
    val units = if (count == 1) "episode" else "episodes"
    return if (partial) "$count $units left" else "$count $units"
}
