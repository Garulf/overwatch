package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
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
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.ui.theme.OverwatchColors

private val CARD_WIDTH = 190.dp
private val ART_HEIGHT = 107.dp
private const val FOCUSED_SCALE = 1.03f
private const val NEW_BANNER_MAX_WIDTH = 0.9f
private val NEW_BANNER_HEIGHT = 18.dp
private val NEW_BANNER_RISE = (-3.75).dp
private val NewBannerFill = Color(0xFF1A9FFF)
private val NewBannerShadow = RectShadow(Color(0xFF253553), 6.dp, offset = DpOffset(0.dp, 0.75.dp))

fun episodeTag(ratingKey: String) = "episode-$ratingKey"

@Composable
fun EpisodeCard(
    episode: PlexItem,
    imageLoader: ImageLoader,
    isNew: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .testTag(episodeTag(episode.ratingKey))
            .width(CARD_WIDTH)
            .scale(if (focused) FOCUSED_SCALE else 1f)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(CARD_WIDTH, ART_HEIGHT).focusOutline(focused)) {
            Box(Modifier.fillMaxSize().clip(RectangleShape).background(OverwatchColors.Card)) {
                AsyncImage(
                    model = episodePath(episode)?.let { PlexArt(it, PlexArtSizes.EPISODE) },
                    contentDescription = null,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isWatched(episode)) WatchedCheck(Modifier.align(Alignment.TopStart).padding(4.dp))
                ProgressBar(progressOf(episode), Modifier.align(Alignment.BottomStart))
            }
            if (isNew) NewBanner(Modifier.align(Alignment.TopCenter).offset(y = NEW_BANNER_RISE))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            episodeNumber(episode).takeIf { it.isNotEmpty() }?.let {
                Text(it, color = OverwatchColors.Text, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            }
            Text(episodeLength(episode), color = OverwatchColors.Muted, fontSize = 7.sp, maxLines = 1)
        }
        Text(
            episode.title,
            color = OverwatchColors.Soft,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Steam's "new" banner: bold uppercase on blue, centred on the top edge. */
@Composable
private fun NewBanner(modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth(NEW_BANNER_MAX_WIDTH)
            .wrapContentWidth()
            .height(NEW_BANNER_HEIGHT)
            .rectShadow(NewBannerShadow)
            .background(NewBannerFill)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "NEW",
            color = OverwatchColors.Text,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.375.sp,
            maxLines = 1,
        )
    }
}
