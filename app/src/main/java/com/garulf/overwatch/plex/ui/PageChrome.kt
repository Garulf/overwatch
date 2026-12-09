package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.garulf.overwatch.ui.theme.OverwatchColors

const val HERO_FRACTION = 0.45f
val PAGE_EDGE = 32.dp
private const val HERO_SHADE_START = 0.85f
private val LOGO_MAX_WIDTH = 300.dp
private val LOGO_MAX_HEIGHT = 120.dp

val PageBackground = Brush.verticalGradient(listOf(OverwatchColors.PageTop, OverwatchColors.PageBottom))

/**
 * The art across the top of a Plex page, shaded only at its bottom edge, with the title
 * logo bottom-left. Without a logo (or when it fails to load) the title is drawn in its place.
 */
@Composable
fun PlexHero(
    artPath: String?,
    logoPath: String?,
    title: String,
    kicker: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    var logoFailed by remember(logoPath) { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().fillMaxHeight(HERO_FRACTION)) {
        AsyncImage(
            model = artPath?.let { PlexArt(it, PlexArtSizes.HERO) },
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(HERO_SHADE_START to Color.Transparent, 1f to OverwatchColors.PageTop),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = PAGE_EDGE, bottom = 16.dp)) {
            if (logoPath != null && !logoFailed) {
                AsyncImage(
                    model = PlexArt(logoPath, PlexArtSizes.LOGO),
                    contentDescription = title,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.sizeIn(maxWidth = LOGO_MAX_WIDTH, maxHeight = LOGO_MAX_HEIGHT),
                )
            } else {
                kicker?.let {
                    Text(it, color = OverwatchColors.StatGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                Text(
                    title,
                    color = Color.White,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** An uppercase muted label over a white value, like Steam's LAST PLAYED / PLAY TIME columns. */
@Composable
fun StatColumn(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(label.uppercase(), color = OverwatchColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

val PillShape = RoundedCornerShape(50)

/** Look of one pill tab: selected is dark grey, focused is light, otherwise bare text. */
fun pillColors(selected: Boolean, focused: Boolean): Pair<Color, Color> = when {
    focused -> OverwatchColors.Soft to OverwatchColors.Background
    selected -> OverwatchColors.Segment to Color.White
    else -> Color.Transparent to Color.White
}

@Composable
fun PillLabel(label: String, selected: Boolean, focused: Boolean, modifier: Modifier = Modifier) {
    val (fill, text) = pillColors(selected, focused)
    Text(
        text = label.uppercase(),
        color = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        maxLines = 1,
        modifier = modifier
            .background(fill, PillShape)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    )
}
