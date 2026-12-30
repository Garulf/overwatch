package com.garulf.overwatch.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.CustomArtwork
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.watchlater.WatchAction
import com.garulf.overwatch.watchlater.watchClick
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppBanner
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.ui.GameCapsuleArt
import com.garulf.overwatch.games.ui.MoonlightBadge
import com.garulf.overwatch.games.ui.WideGameArt
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.ui.VideoPortraitArt
import com.garulf.overwatch.youtube.ui.VideoThumb
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.ART_CORNER
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

private const val FOCUSED_SCALE = 1.02f
private val artShape = RoundedCornerShape(ART_CORNER)
private val BANNER_ASPECT = 16f / 9f

/** Size and look of one shelf capsule; [tint] colours the hero's banner fallback and the focus glow. */
data class CapsuleStyle(val width: Dp, val height: Dp, val hero: Boolean, val focused: Boolean, val tint: Color)

@Composable
fun AppCapsule(
    app: LaunchableApp,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    removeRecent: (() -> Unit)? = null,
) {
    CapsuleFrame(style, onClick, modifier, TileItem(app).copy(removeRecent = removeRecent)) {
        if (style.hero) HeroAppArt(app, style.tint, imageLoader) else PortraitAppArt(app, imageLoader)
    }
}

@Composable
internal fun ResumeCapsule(
    entry: ResumeShelfEntry,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOptions: (() -> Unit)? = null,
    okLabel: String = "Open",
) {
    val card = entry.card
    val plex = (entry.matched as? MediaShelfEntry)?.item?.let(::widePath)
    val video = card.itemKey?.takeIf { it.startsWith("youtube:") }?.substringAfter(':')
    CapsuleFrame(style, onClick, modifier, onOptions = onOptions, okLabel = okLabel) {
        when {
            plex != null -> AsyncImage(
                model = PlexArt(plex, PlexArtSizes.WIDE),
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            video != null -> VideoThumb(video, ThumbKind.WIDE, card.title, imageLoader, Modifier.fillMaxSize())
            entry.app != null -> HeroAppArt(entry.app, style.tint, imageLoader)
            else -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(OverwatchColors.Card, style.tint))))
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(style.height * 0.52f).background(titleShade))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = entry.location,
                color = OverwatchColors.Soft,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.title,
                color = OverwatchColors.Text,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        NewTag(card.action.uppercase(), Modifier.align(Alignment.TopCenter))
        ProgressBar(entry.progress, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun MediaCapsule(
    entry: MediaShelfEntry,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOptions: (() -> Unit)? = null,
    okLabel: String = "Open",
) {
    val item = entry.item
    val title = remember(item) { mediaTitle(item) }
    CapsuleFrame(style, onClick, modifier, onOptions = onOptions, okLabel = okLabel) {
        if (style.hero) MediaHeroArt(item, title, imageLoader) else MediaPosterArt(item, title, imageLoader)
        ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
        entry.tag?.let { NewTag(it, Modifier.align(Alignment.TopCenter)) }
    }
}

/**
 * A game on the shelf or in search. The wide Steam header carries its own logo, so it gets no title overlay.
 * [tag] is set only where the kind needs saying, as in search.
 */
@Composable
fun GameCapsule(
    entry: GameEntry,
    hostId: String,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    removeRecent: (() -> Unit)? = null,
) {
    CapsuleFrame(style, onClick, modifier, TileItem(entry).copy(removeRecent = removeRecent)) {
        when {
            !style.hero -> GameCapsuleArt(entry, imageLoader, Modifier.fillMaxSize(), hostId)
            else -> WideGameArt(entry, imageLoader)
        }
        MoonlightBadge(entry)
    }
}

/** An upload on the shelf or in search. The wide hero carries no title overlay: the now line under the shelf names it. */
@Composable
fun VideoCapsule(
    video: YouTubeVideo,
    style: CapsuleStyle,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOptions: (() -> Unit)? = null,
    okLabel: String = "Open",
) {
    CapsuleFrame(style, onClick, modifier, onOptions = onOptions, okLabel = okLabel) {
        if (style.hero) {
            VideoThumb(video.videoId, ThumbKind.WIDE, video.title, imageLoader, Modifier.fillMaxSize())
        } else {
            VideoPortraitArt(video, imageLoader)
        }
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
internal fun NewTag(text: String, modifier: Modifier) {
    val accent = LocalAccent.current
    Text(
        text = text,
        color = Color.White,
        fontSize = 7.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.1.em,
        maxLines = 1,
        modifier = modifier
            .background(accent, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun EmptyCapsule(style: CapsuleStyle, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CapsuleFrame(style, onClick, modifier) {
        Text(
            text = "Browse all apps",
            color = OverwatchColors.Soft,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
        )
    }
}

@Composable
internal fun CapsuleFrame(
    style: CapsuleStyle,
    onClick: () -> Unit,
    modifier: Modifier,
    item: TileItem? = null,
    onOptions: (() -> Unit)? = null,
    watchAction: WatchAction? = null,
    okLabel: String = "Open",
    content: @Composable BoxScope.() -> Unit,
) {
    val clicks = if (watchAction != null) Modifier.watchClick(watchAction, onClick, okLabel)
        else Modifier.tileClick(item, onClick, okLabel, onOptions)
    CapsuleSurface(style, modifier, clicks, content)
}

@Composable
internal fun CapsuleSurface(
    style: CapsuleStyle,
    modifier: Modifier,
    clicks: Modifier,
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
            .then(clicks)
            .clip(artShape)
            .background(OverwatchColors.Card),
        content = content,
    )
}

@Composable
internal fun PortraitAppArt(app: LaunchableApp, imageLoader: ImageLoader) {
    val art = LocalArtwork.current[app.itemKey]
    CustomArtwork(art?.get(GridKind.COVER), app.label, imageLoader) {
        PortraitAppFallback(app, imageLoader, art?.get(GridKind.HEADER))
    }
}

/** The automatic SteamGridDB cover (unless a header was chosen), else the banner, cropped to cover the card; with neither, the icon above the name. */
@Composable
private fun PortraitAppFallback(app: LaunchableApp, imageLoader: ImageLoader, header: String?) {
    val cover = header ?: app.gridArt(GridKind.COVER)
    var covered by remember(app, cover) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (!covered) {
            if (header != null) IconAndLabel(app, imageLoader)
            else AppBanner(app, imageLoader) { loaded, _ -> if (!loaded) IconAndLabel(app, imageLoader) }
        }
        cover?.let { art ->
            AsyncImage(
                model = art,
                contentDescription = app.label,
                imageLoader = imageLoader,
                onSuccess = { covered = true },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun IconAndLabel(app: LaunchableApp, imageLoader: ImageLoader) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AsyncImage(
            model = app.artKey(ArtKind.ICON),
            contentDescription = null,
            imageLoader = imageLoader,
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
internal fun HeroAppArt(app: LaunchableApp, tint: Color, imageLoader: ImageLoader) {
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
        CustomArtwork(LocalArtwork.current[app.itemKey]?.get(GridKind.HEADER), app.label, imageLoader) {
            AutomaticBanner(app, tint, imageLoader, style)
        }
    }
}

@Composable
private fun AutomaticBanner(app: LaunchableApp, tint: Color, imageLoader: ImageLoader, style: BannerArtStyle) {
    AppBanner(app, imageLoader) { loaded, _ ->
        if (loaded) return@AppBanner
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
