package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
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

const val HERO_FRACTION = 0.467f
val PAGE_EDGE = 27.dp
private val TOP_SHADE_HEIGHT = 56.dp
private val LOGO_START = 19.5.dp
private val LOGO_BOTTOM = 12.dp
private val LOGO_MAX_WIDTH = 460.dp
private val LOGO_MAX_HEIGHT = 114.dp
private val InfoLabel = OverwatchColors.MenuIdle
private val PageCentre = Color(0xFF2C323D)
private val PageEdge = Color(0xFF151616)
private val TitleShade = Brush.verticalGradient(
    0f to Color.Transparent,
    0.45f to OverwatchColors.Background.copy(alpha = 0.18f),
    1f to OverwatchColors.Background.copy(alpha = 0.78f),
)
private val TopShade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))
private const val PAGE_GLOW_X = 0.45f
private const val PAGE_GLOW_Y = 0.35f

/** Steam's page background: a radial glow at (45%, 35%) reaching the page's width and height, dark at the edges. */
fun Modifier.pageBackground(): Modifier = drawWithCache {
    val centre = Offset(size.width * PAGE_GLOW_X, size.height * PAGE_GLOW_Y)
    val glow = Brush.radialGradient(listOf(PageCentre, PageEdge), center = centre, radius = size.height)
    val stretch = size.width / size.height
    val square = Size(size.height, size.height)
    val squareLeft = Offset(centre.x * (1f - 1f / stretch), 0f)
    onDrawBehind {
        scale(scaleX = stretch, scaleY = 1f, pivot = centre) { drawRect(glow, topLeft = squareLeft, size = square) }
    }
}

/**
 * The art across the top of a page, with a hard bottom edge, a light shade along its top and
 * the title logo bottom-left. Without a logo (or when it fails to load) the title is drawn in its place.
 */
@Composable
fun PageHero(
    art: Any?,
    logo: Any?,
    title: String,
    kicker: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
    fallbackArt: Any? = null,
    fallbackLogo: Any? = null,
    preferredArt: Any? = null,
    preferredLogo: Any? = null,
) {
    var pictures by remember(preferredArt, art, fallbackArt) {
        mutableStateOf(listOfNotNull(preferredArt, art, fallbackArt))
    }
    var logos by remember(preferredLogo, logo, fallbackLogo) {
        mutableStateOf(listOfNotNull(preferredLogo, logo, fallbackLogo))
    }
    Box(modifier.fillMaxWidth().fillMaxHeight(HERO_FRACTION)) {
        pictures.firstOrNull()?.let { picture ->
            AsyncImage(
                model = picture,
                onError = { pictures = pictures.drop(1) },
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.fillMaxWidth().height(TOP_SHADE_HEIGHT).background(TopShade))
        Box(Modifier.fillMaxSize().background(TitleShade))
        Column(Modifier.align(Alignment.BottomStart).padding(start = LOGO_START, end = PAGE_EDGE, bottom = LOGO_BOTTOM)) {
            val mark = logos.firstOrNull()
            if (mark != null) {
                AsyncImage(
                    model = mark,
                    contentDescription = title,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onError = { logos = logos.drop(1) },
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
