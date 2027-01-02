package com.garulf.overwatch.next.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.runtime
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.player.UpNextCountdown
import com.garulf.overwatch.ui.theme.LocalAccent

private const val PLOT_LINES = 3
private val WIDTH = 500.dp
private val SHADE_WIDTH = 960.dp
private const val SHADE_FLATTEN = 0.42f

/** [leaveLabel] names the way out: back to the credits, or to where the video was opened. */
@Composable
internal fun NextUpNext(
    item: PlexItem,
    ended: Boolean,
    countdown: UpNextCountdown,
    leaveLabel: String,
    play: () -> Unit,
    leave: () -> Unit,
    focus: FocusRequester,
    imageLoader: ImageLoader?,
    modifier: Modifier = Modifier,
) {
    val shown = item.displayItem()
    val glass = Color.White.copy(alpha = DISC_ALPHA)
    UpNextOverlay(
        picture = (episodePath(shown) ?: shown.grandparentArt)?.let { PlexArt(it, PlexArtSizes.EPISODE) },
        title = shown.grandparentTitle?.takeIf { shown.kind == PlexKind.EPISODE } ?: shown.title,
        facts = listOfNotNull(shown.episodeLabel ?: shown.year?.toString(), shown.runtime),
        timing = if (countdown.active) "Playing in ${countdown.seconds}s" else null,
        left = { if (countdown.active) countdown.fraction else null },
        imageLoader,
        modifier,
        plot = shown.summary?.takeIf { ended && it.isNotBlank() },
    ) {
        NextPill("Play now", play, Modifier.focusRequester(focus), background = glass)
        NextPill(leaveLabel, leave, Modifier.onFocusChanged { if (it.isFocused) countdown.cancel() }, background = glass)
    }
}

/**
 * What is up next, in the corner where the controls name what is playing. [picture] is anything the image loader can show.
 * [timing] says when it comes, and [left] is how much of the wait is left, or null when nothing is waiting.
 */
@Composable
internal fun UpNextOverlay(
    picture: Any?,
    title: String,
    facts: List<String>,
    timing: String?,
    left: () -> Float?,
    imageLoader: ImageLoader?,
    modifier: Modifier = Modifier,
    plot: String? = null,
    buttons: (@Composable RowScope.() -> Unit)? = null,
) {
    val tokens = LocalNextTokens.current
    Box(modifier.fillMaxSize().cornerShade(), contentAlignment = Alignment.BottomStart) {
        Column(Modifier.padding(start = SAFE_X, bottom = BUTTONS_BOTTOM).width(WIDTH)) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (picture != null && imageLoader != null) UpNextPicture(picture, imageLoader)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BasicText("Up next", style = NextType.item.copy(color = tokens.screen))
                        if (timing != null) BasicText(timing, style = NextType.clock.copy(color = tokens.dim))
                    }
                    BasicText(title, style = NextType.title.copy(color = tokens.screen), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    BasicText(
                        facts.joinToString("  "),
                        style = NextType.item.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (plot != null) PlotText(plot, PLOT_LINES, fadeFrom = 0.5f, modifier = Modifier.padding(top = 10.dp), ink = tokens.dim)
            WaitLine(left)
            if (buttons != null) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
        }
    }
}

@Composable
private fun UpNextPicture(picture: Any, imageLoader: ImageLoader) {
    val shape = NextShape.THUMBNAIL
    AsyncImage(
        model = picture,
        contentDescription = null,
        imageLoader = imageLoader,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(shape.width, shape.height).clip(RoundedCornerShape(shape.corner)).background(LocalNextTokens.current.line),
    )
}

@Composable
private fun WaitLine(left: () -> Float?) {
    val track = LocalNextTokens.current.track
    val accent = LocalAccent.current
    Spacer(
        Modifier.padding(top = 14.dp).fillMaxWidth().height(3.dp).drawBehind {
            val share = left() ?: return@drawBehind
            drawRect(track)
            drawRect(accent, size = size.copy(width = size.width * share))
        },
    )
}

/** Darkens the corner the text is in and leaves the rest of the picture alone. */
private fun Modifier.cornerShade(): Modifier = drawBehind {
    val corner = Offset(0f, size.height)
    val reach = SHADE_WIDTH.toPx()
    val shade = Brush.radialGradient(
        0f to Color.Black.copy(alpha = 0.85f), 0.6f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent, center = corner, radius = reach,
    )
    scale(scaleX = 1f, scaleY = SHADE_FLATTEN, pivot = corner) { drawCircle(shade, reach, corner) }
}
