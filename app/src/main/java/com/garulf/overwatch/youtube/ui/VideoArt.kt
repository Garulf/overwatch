package com.garulf.overwatch.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import com.garulf.overwatch.youtube.YouTubeVideo

private const val THUMB_ASPECT = 16f / 9f
private const val TITLE_MAX_LINES = 4

@Composable
fun VideoThumb(
    videoId: String,
    kind: ThumbKind,
    contentDescription: String,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    var failed by remember(videoId, kind) { mutableStateOf(false) }
    if (failed) {
        Box(modifier.background(OverwatchColors.Card))
    } else {
        AsyncImage(
            model = YouTubeThumb(videoId, kind),
            contentDescription = contentDescription,
            imageLoader = imageLoader,
            placeholder = ColorPainter(OverwatchColors.Card),
            onError = { failed = true },
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

@Composable
fun VideoPortraitArt(video: YouTubeVideo, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(OverwatchColors.Card)) {
        VideoThumb(
            videoId = video.videoId,
            kind = ThumbKind.CARD,
            contentDescription = video.title,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxWidth().aspectRatio(THUMB_ASPECT),
        )
        Text(
            text = video.title,
            color = OverwatchColors.Text,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = TITLE_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp),
        )
    }
}
