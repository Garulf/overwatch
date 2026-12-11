package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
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
import com.garulf.overwatch.ui.theme.OverwatchColors

const val HERO_FRACTION = 0.45f
val PAGE_EDGE = 27.dp
private val LOGO_START = 32.dp
private const val HERO_SHADE_START = 0.85f
private val LOGO_MAX_WIDTH = 300.dp
private val LOGO_MAX_HEIGHT = 120.dp
private val InfoLabel = Color.White.copy(alpha = 0.7f)

val PageBackground = Brush.verticalGradient(listOf(OverwatchColors.PageTop, OverwatchColors.PageBottom))

/**
 * The art across the top of a page, shaded only at its bottom edge, with the title
 * logo bottom-left. Without a logo (or when it fails to load) the title is drawn in its place.
 */
@Composable
fun PageHero(
    art: Any?,
    logo: Any?,
    title: String,
    kicker: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    var logoFailed by remember(logo) { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().fillMaxHeight(HERO_FRACTION)) {
        AsyncImage(
            model = art,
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
        Column(Modifier.align(Alignment.BottomStart).padding(start = LOGO_START, bottom = 16.dp)) {
            if (logo != null && !logoFailed) {
                AsyncImage(
                    model = logo,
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

/** One of Steam's info items: a small uppercase label over its value, left out when there is no value. */
@Composable
fun InfoItem(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(
            label.uppercase(),
            color = InfoLabel,
            fontSize = 9.sp,
            lineHeight = 16.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.375.sp,
        )
        Text(value, color = Color.White, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    }
}

data class InfoStat(val label: String, val value: String)

/** How the button plays, as the first info item: PLAYS while it can play, STATUS when it explains why not. */
fun howInfo(how: String, enabled: Boolean): InfoStat? {
    if (how.isBlank()) return null
    return InfoStat(if (enabled) "PLAYS" else "STATUS", how.replaceFirstChar(Char::uppercaseChar))
}
