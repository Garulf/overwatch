package com.garulf.overwatch.home.band

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.rememberAsyncImagePainter
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.color
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import kotlin.math.max

val BAND_CARD_WIDTH = 225.dp
private val DATE_HEIGHT = 16.5.dp
private val DATE_BOTTOM_PADDING = 1.5.dp
private val ART_HEIGHT = 126.6.dp
private val PANEL_HEIGHT = 72.dp
val BAND_CARD_HEIGHT = DATE_HEIGHT + ART_HEIGHT + PANEL_HEIGHT
private val CARD_PADDING = 7.5.dp
private val TITLE_GAP = 6.dp
private val CATEGORY_GAP = 4.5.dp
private val OVERLAY_RISE = 2.25.dp
private val AVATAR_SIZE = 72.dp
private const val SUMMARY_MAX_LINES = 6

private const val FOCUS_MS = 200
private const val OVERLAY_DELAY_MS = 150
private val FocusEasing = CubicBezierEasing(0.17f, 0.45f, 0.14f, 0.83f)
private const val FOCUSED_ART_SCALE = 1.03f
private const val FOCUSED_BRIGHTNESS = 0.3f

private val PanelFill = Color(0x26FFFFFF)
private val FocusedPanelFill = Color(0xFFACB2C9).copy(alpha = 0.28f)
private val FocusTint = Color(0xFF0056D6)
private val LIVE_CATEGORIES = setOf("WATCHING NOW", "PLAYING NOW")
private const val ONLINE_CATEGORY = "PAUSED"
private const val OFFLINE_CATEGORY = "LAST HERE"

/**
 * One Big Picture event card: a date line, 16:9 art and a translucent title panel. Focus draws no
 * outline; the art darkens under a blue tint and the category and summary fade in over it.
 */
@Composable
fun BandCardView(
    card: BandCard,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RecomposeProbe("card")
    val game = ((card.target as? BandTarget.Open)?.page as? Page.Game)?.let { TileItem(it.key, card.title) }
    val header = game?.let { LocalArtwork.current[it.key]?.get(GridKind.HEADER) }
    var focused by remember { mutableStateOf(false) }
    val progress = animateFloatAsState(if (focused) 1f else 0f, tween(FOCUS_MS, easing = FocusEasing), label = "cardFocus")
    val panel = animateColorAsState(
        if (focused) FocusedPanelFill else PanelFill,
        tween(FOCUS_MS, easing = FocusEasing),
        label = "cardPanel",
    )
    Column(
        modifier
            .testTag(bandCardTag(card.key))
            .width(BAND_CARD_WIDTH)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tileClick(game, onClick),
    ) {
        Text(
            text = card.dateLabel,
            color = OverwatchColors.MenuIcon,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(DATE_HEIGHT).padding(bottom = DATE_BOTTOM_PADDING),
        )
        Box(Modifier.size(BAND_CARD_WIDTH, ART_HEIGHT).clipToBounds()) {
            when (val art = card.art) {
                is BandArt.Avatar -> AvatarArt(art.profile, progress)
                else -> ImageArt(header ?: artModel(art), imageLoader, progress)
            }
            FocusOverlay(card, visible = focused)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .height(PANEL_HEIGHT)
                .drawBehind { drawRect(panel.value) }
                .padding(CARD_PADDING),
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(TITLE_GAP))
            Text(
                text = card.subtitle,
                color = OverwatchColors.MenuIcon,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun artModel(art: BandArt): Any? = when (art) {
    is BandArt.Plex -> art.path?.let { PlexArt(it, PlexArtSizes.WIDE) }
    is BandArt.Video -> YouTubeThumb(art.videoId, ThumbKind.WIDE)
    is BandArt.Steam -> SteamArt(art.appId, SteamArtKind.HEADER)
    is BandArt.Avatar -> null
}

/** The art and its focus treatment are drawn in the draw phase, so the 200 ms focus animation never recomposes. */
@Composable
private fun ImageArt(model: Any?, imageLoader: ImageLoader, progress: State<Float>) {
    val painter = model?.let { rememberAsyncImagePainter(it, imageLoader, contentScale = ContentScale.Crop) }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val t = progress.value
                val filter = focusColorFilter(t)
                drawRect(OverwatchColors.Card, colorFilter = filter)
                if (painter != null) {
                    val scale = 1f + (FOCUSED_ART_SCALE - 1f) * t
                    scale(scale) { drawCropped(painter, filter) }
                }
            },
    )
}

private fun DrawScope.drawCropped(painter: Painter, filter: ColorFilter?) {
    val intrinsic = painter.intrinsicSize
    if (intrinsic == Size.Unspecified || intrinsic.width <= 0f || intrinsic.height <= 0f) {
        with(painter) { draw(size, colorFilter = filter) }
        return
    }
    val fill = max(size.width / intrinsic.width, size.height / intrinsic.height)
    val drawn = Size(intrinsic.width * fill, intrinsic.height * fill)
    translate((size.width - drawn.width) / 2f, (size.height - drawn.height) / 2f) {
        with(painter) { draw(drawn, colorFilter = filter) }
    }
}

@Composable
private fun AvatarArt(profile: Profile, progress: State<Float>) {
    Box(
        Modifier
            .fillMaxSize()
            .background(profile.accent.color)
            .drawWithContent {
                val t = progress.value
                scale(1f + (FOCUSED_ART_SCALE - 1f) * t) { this@drawWithContent.drawContent() }
                if (t > 0f) {
                    drawRect(Color.Black, alpha = (1f - FOCUSED_BRIGHTNESS) * t)
                    drawRect(FocusTint, alpha = t, blendMode = BlendMode.Multiply)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AvatarTile(profile, AVATAR_SIZE)
    }
}

@Composable
private fun FocusOverlay(card: BandCard, visible: Boolean) {
    val rise = with(LocalDensity.current) { OVERLAY_RISE.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(FOCUS_MS, delayMillis = OVERLAY_DELAY_MS, easing = FocusEasing)) +
            slideInVertically(tween(FOCUS_MS, delayMillis = OVERLAY_DELAY_MS, easing = FocusEasing)) { rise },
        exit = fadeOut(tween(FOCUS_MS, easing = FocusEasing)),
    ) {
        Column(Modifier.fillMaxSize().padding(CARD_PADDING)) {
            if (card.category.isNotEmpty()) {
                Text(
                    text = card.category,
                    color = categoryColor(card.category),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = CATEGORY_GAP),
                )
            }
            card.summary?.let {
                Text(
                    text = it,
                    color = Color.White,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    maxLines = SUMMARY_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun categoryColor(category: String): Color = when (category) {
    in LIVE_CATEGORIES -> OverwatchColors.Green
    ONLINE_CATEGORY -> OverwatchColors.PersonaOnline
    OFFLINE_CATEGORY -> OverwatchColors.MenuIcon
    else -> OverwatchColors.Accent
}

private const val FILTER_STEPS = 64
private val focusFilters = arrayOfNulls<ColorFilter>(FILTER_STEPS + 1)

/** The focused art filter at [progress], quantised so each step's filter is built once. */
private fun focusColorFilter(progress: Float): ColorFilter? {
    val step = (progress.coerceIn(0f, 1f) * FILTER_STEPS).toInt()
    if (step == 0) return null
    return focusFilters[step] ?: ColorFilter.colorMatrix(focusColorMatrix(step / FILTER_STEPS.toFloat()))
        .also { focusFilters[step] = it }
}

/**
 * CSS `brightness(0.3) saturate(0)` under a `#0056D6` multiply layer, blended in by [progress]:
 * saturation and brightness move toward their focused values and each channel is scaled by the
 * tint at the same opacity.
 */
internal fun focusColorMatrix(progress: Float): ColorMatrix {
    val saturation = 1f - progress
    val brightness = 1f - (1f - FOCUSED_BRIGHTNESS) * progress
    val tint = floatArrayOf(FocusTint.red, FocusTint.green, FocusTint.blue).map { 1f - progress + progress * it }
    val luma = floatArrayOf(0.2126f, 0.7152f, 0.0722f)
    val values = FloatArray(20)
    for (row in 0..2) {
        for (column in 0..2) {
            val own = if (row == column) 1f else 0f
            val saturated = luma[column] + (own - luma[column]) * saturation
            values[row * 5 + column] = saturated * brightness * tint[row]
        }
    }
    values[18] = 1f
    return ColorMatrix(values)
}
