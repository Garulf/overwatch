package com.garulf.overwatch.next.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.episodeNumber
import com.garulf.overwatch.next.ui.runtime
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.player.UpNextCountdown
import com.garulf.overwatch.ui.theme.LocalAccent

private const val PLOT_LINES = 3
private val PANEL_WIDTH = 260.dp
private val PANEL_MAX_HEIGHT = 340.dp
private val PANEL_SHAPE = RoundedCornerShape(14.dp)
private val PICTURE_SHAPE = RoundedCornerShape(9.dp)

/** A titled list over the corner of the video, where the More menu opens. */
@Composable
internal fun NextPlayerPanels(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(end = SAFE_X, bottom = PLAYER_PANEL_BOTTOM), contentAlignment = Alignment.BottomEnd) {
        Row(Modifier.background(LocalNextTokens.current.seat, PANEL_SHAPE), content = content)
    }
}

@Composable
internal fun NextPlayerColumn(title: String, rows: @Composable ColumnScope.() -> Unit) {
    val tokens = LocalNextTokens.current
    Column(Modifier.width(PANEL_WIDTH).padding(8.dp)) {
        BasicText(
            title,
            style = NextType.row.copy(color = tokens.screen),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Column(Modifier.heightIn(max = PANEL_MAX_HEIGHT).verticalScroll(rememberScrollState()).focusGroup(), content = rows)
    }
}

@Composable
internal fun NextPlayerError(message: String, retry: () -> Unit, external: () -> Unit, exit: () -> Unit, focus: FocusRequester) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BasicText(message, style = NextType.row.copy(color = LocalNextTokens.current.screen))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NextPill("Try again", retry, Modifier.focusRequester(focus))
            NextPill("Open in Plex app", external)
            NextPill("Back", exit)
        }
    }
}

/** [leaveLabel] names the way out: back to the credits, or to where the video was opened. */
@Composable
internal fun NextUpNextCard(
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
    UpNextFrame(
        width = if (ended) 480.dp else 380.dp,
        timing = if (countdown.active) "Playing in ${countdown.seconds}s" else null,
        left = { if (countdown.active) countdown.fraction else 0f },
        modifier,
    ) {
        UpNextTitle(
            (episodePath(shown) ?: shown.grandparentArt)?.let { PlexArt(it, PlexArtSizes.EPISODE) },
            above = shown.grandparentTitle,
            title = shown.title,
            facts = listOfNotNull(shown.episodeNumber, shown.runtime).joinToString(" · "),
            imageLoader,
        )
        if (ended) shown.summary?.takeIf(String::isNotBlank)?.let {
            BasicText(
                it,
                style = NextType.body.copy(color = LocalNextTokens.current.dim), maxLines = PLOT_LINES, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NextPill("Play now", play, Modifier.focusRequester(focus))
            NextPill(leaveLabel, leave, Modifier.onFocusChanged { if (it.isFocused) countdown.cancel() })
        }
    }
}

/** The box around what is up next. [timing] says when it comes, and [left] is how much of the wait is left. */
@Composable
internal fun UpNextFrame(width: Dp, timing: String?, left: () -> Float, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    Column(
        modifier
            .padding(horizontal = SAFE_X, vertical = 34.dp)
            .width(width)
            .clip(PANEL_SHAPE)
            .background(tokens.seat),
    ) {
        Spacer(Modifier.fillMaxWidth().height(3.dp).drawBehind { drawRect(accent, size = size.copy(width = size.width * left())) })
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Up next", style = NextType.row.copy(color = tokens.screen), modifier = Modifier.weight(1f))
                if (timing != null) BasicText(timing, style = NextType.meta.copy(color = tokens.dim, fontFeatureSettings = "tnum"))
            }
            content()
        }
    }
}

/** [picture] is anything the image loader can show. */
@Composable
internal fun UpNextTitle(picture: Any?, above: String?, title: String, facts: String, imageLoader: ImageLoader?) {
    val tokens = LocalNextTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (picture != null && imageLoader != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(128.dp, 72.dp).clip(PICTURE_SHAPE).background(tokens.line),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            above?.let {
                BasicText(it, style = NextType.meta.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicText(title, style = NextType.item.copy(color = tokens.screen), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(facts, style = NextType.meta.copy(color = tokens.dim), maxLines = 1)
        }
    }
}
