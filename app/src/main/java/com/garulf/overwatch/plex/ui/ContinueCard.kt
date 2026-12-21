package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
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
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.watchClick

private val CARD_WIDTH = 190.dp
private val CARD_HEIGHT = 107.dp
private val RING_CLEARANCE = 6.dp

fun continueTag(ratingKey: String) = "continue-$ratingKey"

fun continueLabel(item: PlexItem): String =
    if (item.kind == PlexKind.EPISODE) episodeNumbers(item).joinToString(" · ").ifEmpty { "EPISODE" } else "FILM"

fun continueFoot(item: PlexItem): String? =
    formatTimeLeft(item)?.takeIf { item.viewOffsetMs > 0 }?.let { "$it LEFT" }

@Composable
fun ContinueCard(
    item: PlexItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val art = widePath(item.displayItem())?.let { PlexArt(it, PlexArtSizes.WIDE) }
    val glow = rememberArtGlow(art, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Column(
        modifier
            .testTag(continueTag(item.ratingKey))
            .width(CARD_WIDTH)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .watchClick(LocalWatchLater.current?.action(item), onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = continueLabel(item),
            color = OverwatchColors.MenuIdle,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp,
            modifier = Modifier.padding(bottom = RING_CLEARANCE),
        )
        Box(Modifier.size(CARD_WIDTH, CARD_HEIGHT).capsuleFocus(focused, glow).clip(RectangleShape).background(OverwatchColors.Card)) {
            AsyncImage(
                model = art,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
        }
        Text(
            text = item.continueTitle(),
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            modifier = Modifier.padding(top = RING_CLEARANCE),
        )
        continueFoot(item)?.let { Text(text = it, color = OverwatchColors.MenuIdle, fontSize = 9.sp, maxLines = 1) }
    }
}

private fun PlexItem.continueTitle(): String = if (kind == PlexKind.EPISODE) grandparentTitle ?: title else title
