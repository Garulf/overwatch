package com.garulf.overwatch.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.ui.ART_CORNER
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

private const val FOCUSED_SCALE = 1.02f
private val artShape = RoundedCornerShape(ART_CORNER)
private val BANNER_ASPECT = 16f / 9f

private val FOCUS_BORDER = Color.White.copy(alpha = 0.92f)

/** For items whose size never changes: Compose caches the blurred shadow per size. */
fun Modifier.focusRing(focused: Boolean, shape: Shape = RectangleShape): Modifier =
    if (!focused) {
        this
    } else {
        this
            .dropShadow(shape, Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.55f), offset = DpOffset(0.dp, 9.dp)))
            .dropShadow(shape, Shadow(radius = 13.dp, color = Color.White.copy(alpha = 0.2f), spread = 1.5.dp))
            .border(1.dp, FOCUS_BORDER, shape)
    }

/** Size and look of one shelf capsule; [tint] colours the hero's banner fallback and the focus glow. */
data class CapsuleStyle(val width: Dp, val height: Dp, val hero: Boolean, val focused: Boolean, val tint: Color)

@Composable
fun AppCapsule(
    app: LaunchableApp,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CapsuleFrame(style, onClick, modifier) {
        if (style.hero) HeroAppArt(app, style.tint, imageLoader) else PortraitAppArt(app, imageLoader)
    }
}

@Composable
fun MediaCapsule(
    entry: MediaShelfEntry,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = entry.item
    val title = remember(item) { mediaTitle(item) }
    CapsuleFrame(style, onClick, modifier) {
        if (style.hero) MediaHeroArt(item, title, imageLoader) else MediaPosterArt(item, title, imageLoader)
        ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
        entry.tag?.let { NewTag(it, Modifier.align(Alignment.TopCenter)) }
    }
}

fun mediaTitle(item: PlexItem): String = if (item.kind == PlexKind.EPISODE) item.grandparentTitle ?: item.title else item.title

@Composable
private fun BoxScope.MediaPosterArt(item: PlexItem, title: String, imageLoader: ImageLoader) {
    val art = remember(item.thumb, item.grandparentThumb) { posterPath(item)?.let { PlexArt(it, PlexArtSizes.POSTER) } }
    Text(
        text = title,
        color = OverwatchColors.Text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
    )
    AsyncImage(
        model = art,
        contentDescription = title,
        imageLoader = imageLoader,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
}

private val titleShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))

@Composable
private fun BoxScope.MediaHeroArt(item: PlexItem, title: String, imageLoader: ImageLoader) {
    val art = remember(item.art, item.thumb, item.grandparentArt) { widePath(item)?.let { PlexArt(it, PlexArtSizes.WIDE) } }
    AsyncImage(
        model = art,
        contentDescription = title,
        imageLoader = imageLoader,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(72.dp).background(titleShade))
    Text(
        text = title,
        color = OverwatchColors.Text,
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
    )
}

@Composable
private fun ProgressBar(progress: Float, modifier: Modifier) {
    if (progress <= 0f) return
    Box(modifier.fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.55f))) {
        Box(Modifier.fillMaxWidth(progress).height(3.dp).background(OverwatchColors.Green))
    }
}

@Composable
private fun NewTag(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 7.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.1.em,
        maxLines = 1,
        modifier = modifier
            .background(OverwatchColors.Accent, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun EmptyCapsule(style: CapsuleStyle, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CapsuleFrame(style, onClick, modifier) {
        Text(
            text = "No apps to show",
            color = OverwatchColors.Soft,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun CapsuleFrame(
    style: CapsuleStyle,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (style.focused) FOCUSED_SCALE else 1f,
        animationSpec = tween(FOCUS_MS, easing = SnapEasing),
        label = "capsuleScale",
    )
    Box(
        modifier = modifier
            .size(style.width, style.height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusOutline(style.focused, glow = style.tint)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .clip(artShape)
            .background(OverwatchColors.Card),
        content = content,
    )
}

/** An app has no portrait art: its banner (or icon) and label sit centred on the card. */
@Composable
private fun PortraitAppArt(app: LaunchableApp, imageLoader: ImageLoader) {
    val icon = rememberAsyncImagePainter(model = app.artKey(ArtKind.ICON), imageLoader = imageLoader)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AsyncImage(
            model = app.artKey(ArtKind.BANNER),
            contentDescription = null,
            imageLoader = imageLoader,
            error = icon,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().aspectRatio(BANNER_ASPECT),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = app.label,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeroAppArt(app: LaunchableApp, tint: Color, imageLoader: ImageLoader) {
    BannerArt(
        app = app,
        tint = tint,
        imageLoader = imageLoader,
        style = BannerArtStyle(iconSize = 80.dp, labelSize = 26.sp, padding = 32.dp, gap = 24.dp),
        modifier = Modifier.fillMaxSize(),
    )
}

class BannerArtStyle(val iconSize: Dp, val labelSize: TextUnit, val padding: Dp, val gap: Dp)

/** Icon and label on a tinted card, covered by the banner when the app has one. */
@Composable
fun BannerArt(
    app: LaunchableApp,
    tint: Color,
    imageLoader: ImageLoader,
    style: BannerArtStyle,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(lerp(tint, Color.Black, 0.6f), tint)))
                .padding(horizontal = style.padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(style.gap),
        ) {
            AppIcon(app, imageLoader, Modifier.size(style.iconSize))
            Text(
                text = app.label,
                color = OverwatchColors.Text,
                fontSize = style.labelSize,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AsyncImage(
            model = app.artKey(ArtKind.BANNER),
            contentDescription = app.label,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun AppIcon(app: LaunchableApp, imageLoader: ImageLoader, modifier: Modifier) {
    AsyncImage(
        model = app.artKey(ArtKind.ICON),
        contentDescription = null,
        imageLoader = imageLoader,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}
