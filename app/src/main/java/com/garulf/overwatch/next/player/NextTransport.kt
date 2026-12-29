package com.garulf.overwatch.next.player

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextMenu
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.episodeNumber
import com.garulf.overwatch.next.ui.mediaFacts
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.play.finishTime
import com.garulf.overwatch.plex.player.BedtimeStatus
import com.garulf.overwatch.plex.player.PlayerMenu
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.SeekPreview
import com.garulf.overwatch.plex.player.menus
import com.garulf.overwatch.plex.player.playbackTime
import com.garulf.overwatch.plex.player.playingNow
import com.garulf.overwatch.plex.player.seekKeys
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent

private const val DISC_ALPHA = 0.14f
private const val PLOT_LINES = 2
private val BUTTON = 36.dp
private val PLAY_BUTTON = 44.dp
private val BUTTONS_BOTTOM = 34.dp
private val BAR = 3.dp
private val CHAPTER_GAP = 2.dp
private val KNOB = 5.dp
private val directMenus = listOf(PlayerMenu.SUBTITLES, PlayerMenu.CHAPTERS)

/** Where the player's panels sit: over the buttons that open them. */
internal val PLAYER_PANEL_BOTTOM = BUTTONS_BOTTOM + PLAY_BUTTON + 12.dp

internal class TransportActions(
    val toggle: () -> Unit,
    val step: (KeyEvent) -> Unit,
    val open: (PlayerMenu) -> Unit,
    val showMore: (Boolean) -> Unit,
    val skip: () -> Unit,
    val next: () -> Unit,
)

/** [focus] goes to the button [lastMenu] was opened from, or to the seek bar. */
@Composable
internal fun NextTransport(
    session: PlayerSession,
    focus: FocusRequester,
    lastMenu: PlayerMenu?,
    preview: SeekPreview?,
    moreOpen: Boolean,
    skipLabel: String?,
    actions: TransportActions,
    imageLoader: ImageLoader?,
) {
    val menus = session.menus()
    val (direct, more) = menus.partition { it in directMenus }
    val returnTo = lastMenu?.takeIf { it in menus }
    val moreFocus = remember { FocusRequester() }
    var returnToMore by remember { mutableStateOf(false) }
    val now by rememberMinuteTick()
    LaunchedEffect(returnToMore) {
        if (returnToMore) moreFocus.requestFocusIfAttached()
        returnToMore = false
    }
    Box(Modifier.fillMaxSize().playerShade()) {
        NextClock(now, Modifier.align(Alignment.TopEnd).padding(top = 38.dp, end = SAFE_X))
        Column(Modifier.align(Alignment.BottomStart).padding(start = SAFE_X, end = SAFE_X, bottom = BUTTONS_BOTTOM)) {
            NowPlaying(session, preview, imageLoader)
            if (skipLabel != null) NextPill(skipLabel, actions.skip, Modifier.padding(top = 14.dp))
            NextSeekBar(session, preview, actions, Modifier.padding(top = 14.dp).then(if (returnTo == null) Modifier.focusRequester(focus) else Modifier))
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(PLAY_BUTTON).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val playing = session.playing
                RoundButton(if (playing) NextGlyph.PAUSE else NextGlyph.PLAY, if (playing) "Pause" else "Play", actions.toggle, size = PLAY_BUTTON)
                RoundButton(NextGlyph.RESTART, "Start over", { session.seek(0) })
                if (session.next != null) RoundButton(NextGlyph.SKIP_FORWARD, "Next episode", actions.next)
                Spacer(Modifier.weight(1f))
                direct.forEach { menu ->
                    RoundButton(menu.glyph, menu.label, { actions.open(menu) }, if (menu == returnTo) Modifier.focusRequester(focus) else Modifier)
                }
                if (more.isNotEmpty()) {
                    RoundButton(
                        NextGlyph.MORE_VERTICAL,
                        "More",
                        { actions.showMore(true) },
                        Modifier.focusRequester(moreFocus).then(if (returnTo in more) Modifier.focusRequester(focus) else Modifier),
                        lit = moreOpen,
                    )
                }
            }
        }
        if (moreOpen) {
            NextMenu(
                items = more,
                label = { it.label },
                onChoose = {
                    actions.showMore(false)
                    actions.open(it)
                },
                onDismiss = {
                    actions.showMore(false)
                    returnToMore = true
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = SAFE_X, bottom = PLAYER_PANEL_BOTTOM),
            )
        }
    }
}

@Composable
private fun NowPlaying(session: PlayerSession, preview: SeekPreview?, imageLoader: ImageLoader?) {
    val item = session.media.item
    val shown = item.displayItem()
    val title = if (item.kind == PlexKind.EPISODE) item.grandparentTitle ?: item.title else item.title
    val end = finishTime(session.duration, preview?.target(session.duration) ?: session.position, session.speed)
    if (imageLoader == null) {
        BasicText(title, style = NextType.title.copy(color = LocalNextTokens.current.screen), maxLines = 1)
    } else {
        Box(Modifier.width(260.dp).height(64.dp), contentAlignment = Alignment.BottomStart) {
            LogoTitle(title, session.media.detail.clearLogo?.let { PlexArt(it, PlexArtSizes.LOGO) }, NextType.title, imageLoader)
        }
    }
    shown.episodeLabel?.let {
        BasicText(it, style = NextType.item.copy(color = LocalNextTokens.current.screen), maxLines = 1, modifier = Modifier.padding(top = 10.dp))
    }
    FactsRow(
        facts = mediaFacts(shown, session.media.detail) - setOfNotNull(shown.episodeNumber),
        asides = listOfNotNull(session.playingNow, session.version.label.takeIf { session.media.versions.size > 1 }, end?.let { "Ends at $it" }),
        modifier = Modifier.padding(top = 10.dp),
    )
    BedtimeStatus(session)
    val plot = shown.summary
    if (!session.playing && !plot.isNullOrBlank()) {
        PlotText(plot, PLOT_LINES, fadeFrom = 0.5f, modifier = Modifier.width(380.dp).padding(top = 8.dp))
    }
}

@Composable
private fun NextSeekBar(session: PlayerSession, preview: SeekPreview?, actions: TransportActions, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val position = preview?.target(session.duration) ?: session.position
    val left = (session.duration - position).coerceAtLeast(0)
    val chapters = remember(session.media.chapters, session.duration) { chapterStarts(session.media.chapters.map { it.startMs }, session.duration) }
    Column(modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.seekKeys(actions.step, actions.toggle)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(playbackTime(position), style = NextType.clock.copy(color = if (preview == null) tokens.screen else accent))
            BasicText("−${playbackTime(left)}", style = NextType.clock.copy(color = tokens.dim))
        }
        Spacer(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(KNOB * 2).drawBehind {
                val progress = if (session.duration > 0) (position.toFloat() / session.duration).coerceIn(0f, 1f) else 0f
                drawChapters(chapters, 1f, tokens.screen.copy(alpha = 0.25f))
                drawChapters(chapters, progress, accent)
                drawCircle(if (focused) tokens.screen else accent, (if (focused) KNOB else BAR).toPx(), Offset(size.width * progress, center.y))
            },
        )
    }
}

/** Each chapter's start as a share of the whole, from 0. */
internal fun chapterStarts(startsMs: List<Long>, durationMs: Long): List<Float> {
    if (durationMs <= 0) return listOf(0f)
    return listOf(0f) + startsMs.filter { it in 1 until durationMs }.map { it.toFloat() / durationMs }
}

private fun DrawScope.drawChapters(starts: List<Float>, until: Float, color: Color) {
    val gap = CHAPTER_GAP.toPx()
    val end = size.width * until
    starts.forEachIndexed { index, start ->
        val from = size.width * start + if (index == 0) 0f else gap / 2
        val to = minOf(end, starts.getOrNull(index + 1)?.let { size.width * it - gap / 2 } ?: size.width)
        if (to > from) drawLine(color, Offset(from, center.y), Offset(to, center.y), BAR.toPx())
    }
}

@Composable
private fun RoundButton(
    glyph: NextGlyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = BUTTON,
    lit: Boolean = false,
) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val accented = focused || lit
    Box(
        modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val disc = if (focused) size + 4.dp else size
        Box(
            Modifier.requiredSize(disc).background(if (accented) LocalAccent.current else tokens.screen.copy(alpha = DISC_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            NextIcon(glyph, if (accented) tokens.room else tokens.screen, size = if (size == PLAY_BUTTON) 22.dp else 17.dp)
        }
    }
}

private val PlayerMenu.glyph: NextGlyph
    get() = if (this == PlayerMenu.SUBTITLES) NextGlyph.SUBTITLES else NextGlyph.BOOKMARK

private fun Modifier.playerShade(): Modifier = drawBehind {
    val foot = 270.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)), size.height - foot, size.height))
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), 0f, 90.dp.toPx()))
}
