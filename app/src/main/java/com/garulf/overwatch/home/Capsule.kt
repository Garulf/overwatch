package com.garulf.overwatch.home

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.ui.FlatCrossfade
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.rectShadows
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

val CAPSULE_WIDTH = 120.dp
val CAPSULE_FOCUSED_WIDTH = 387.dp
val CAPSULE_HEIGHT = 181.dp
val CAPSULE_GAP = 8.dp
private const val FOCUSED_SCALE = 1.02f
private const val ART_FADE_MS = 200

private val focusShadows = Modifier.rectShadows(
    RectShadow(Color.Black.copy(alpha = 0.55f), blurRadius = 20.dp, offset = DpOffset(0.dp, 9.dp)),
    RectShadow(Color.White.copy(alpha = 0.2f), blurRadius = 13.dp, spread = 1.5.dp),
)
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

/** For the capsule, whose width animates: draws the same shadows from gradients at any size. */
private fun Modifier.animatedFocusRing(focused: Boolean): Modifier =
    if (!focused) this else this.then(focusShadows).border(1.dp, FOCUS_BORDER, RectangleShape)

@Composable
fun AppCapsule(
    app: LaunchableApp,
    selected: Boolean,
    focused: Boolean,
    tint: Color,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CapsuleFrame(selected = selected, focused = focused, onClick = onClick, modifier = modifier) {
        FlatCrossfade(targetState = selected, durationMillis = ART_FADE_MS) { wide ->
            if (wide) WideArt(app, tint, imageLoader) else IconArt(app, imageLoader)
        }
    }
}

@Composable
fun MediaCapsule(
    entry: MediaShelfEntry,
    selected: Boolean,
    focused: Boolean,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = entry.item
    val title = remember(item) { mediaTitle(item) }
    CapsuleFrame(selected = selected, focused = focused, onClick = onClick, modifier = modifier) {
        FlatCrossfade(targetState = selected, durationMillis = ART_FADE_MS) { wide ->
            if (wide) {
                MediaWideArt(item, title, imageLoader)
            } else {
                MediaPosterArt(item, title, imageLoader)
            }
        }
        entry.tag?.let { NewTag(it, Modifier.align(Alignment.TopCenter)) }
    }
}

fun mediaTitle(item: PlexItem): String = if (item.kind == PlexKind.EPISODE) item.grandparentTitle ?: item.title else item.title

@Composable
private fun MediaPosterArt(item: PlexItem, title: String, imageLoader: ImageLoader) {
    val art = remember(item.thumb, item.grandparentThumb) { posterPath(item)?.let { PlexArt(it, PlexArtSizes.POSTER) } }
    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(CAPSULE_WIDTH).fillMaxHeight()) {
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
}

private val titleShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))

@Composable
private fun MediaWideArt(item: PlexItem, title: String, imageLoader: ImageLoader) {
    val art = remember(item.art, item.thumb, item.grandparentArt) { widePath(item)?.let { PlexArt(it, PlexArtSizes.WIDE) } }
    val progress = progressOf(item)
    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(CAPSULE_FOCUSED_WIDTH).fillMaxHeight()) {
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
        if (progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.55f)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(OverwatchColors.Green))
        }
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
fun EmptyCapsule(focused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CapsuleFrame(selected = false, focused = focused, onClick = onClick, modifier = modifier) {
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
    selected: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val width = animateDpAsState(
        targetValue = if (selected) CAPSULE_FOCUSED_WIDTH else CAPSULE_WIDTH,
        animationSpec = tween(FOCUS_MS, easing = SnapEasing),
        label = "capsuleWidth",
    )
    val scale by animateFloatAsState(
        targetValue = if (focused) FOCUSED_SCALE else 1f,
        animationSpec = tween(FOCUS_MS, easing = SnapEasing),
        label = "capsuleScale",
    )
    Box(
        modifier = modifier
            .animatedWidth(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .animatedFocusRing(focused)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .clip(RectangleShape)
            .background(OverwatchColors.Card),
        content = content,
    )
}

private fun Modifier.animatedWidth(width: State<Dp>): Modifier = layout { measurable, _ ->
    val widthPx = width.value.roundToPx()
    val heightPx = CAPSULE_HEIGHT.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
    layout(widthPx, heightPx) { placeable.place(0, 0) }
}

@Composable
private fun IconArt(app: LaunchableApp, imageLoader: ImageLoader) {
    Column(
        modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(CAPSULE_WIDTH).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppIcon(app, imageLoader, Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            text = app.label,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun WideArt(app: LaunchableApp, tint: Color, imageLoader: ImageLoader) {
    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(CAPSULE_FOCUSED_WIDTH).fillMaxHeight()) {
        BannerArt(
            app = app,
            tint = tint,
            imageLoader = imageLoader,
            style = BannerArtStyle(iconSize = 80.dp, labelSize = 26.sp, padding = 32.dp, gap = 24.dp),
            modifier = Modifier.fillMaxSize(),
        )
    }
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
