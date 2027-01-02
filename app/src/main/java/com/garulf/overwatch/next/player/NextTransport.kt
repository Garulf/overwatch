package com.garulf.overwatch.next.player

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextMenu
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.streamFacts
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.player.BedtimeStatus
import com.garulf.overwatch.plex.player.PlayerLibrary
import com.garulf.overwatch.plex.player.PlayerMenu
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.SeekPreview
import com.garulf.overwatch.plex.player.TitleExtras
import com.garulf.overwatch.plex.player.TitlePicks
import com.garulf.overwatch.plex.player.isStream
import com.garulf.overwatch.plex.player.menus
import com.garulf.overwatch.plex.player.playbackTime
import com.garulf.overwatch.plex.player.seekKeys
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent

internal const val DISC_ALPHA = 0.14f
private const val PLOT_LINES = 3
private val BUTTON = 36.dp
internal val PLAY_BUTTON = 44.dp
internal val BUTTONS_BOTTOM = 36.dp
private val BAR = 3.dp
private val CHAPTER_GAP = 2.dp
private val KNOB = 5.dp

internal enum class NextOverlay { MORE, DETAILS, INFO }

/** Where the player's panels sit: over the buttons that open them. */
internal val PLAYER_PANEL_BOTTOM = BUTTONS_BOTTOM + PLAY_BUTTON + 12.dp

internal class TransportActions(
    val toggle: () -> Unit,
    val step: (KeyEvent) -> Unit,
    val open: (PlayerMenu) -> Unit,
    val overlay: (NextOverlay?) -> Unit,
    val stop: () -> Unit,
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
    overlay: NextOverlay?,
    skipLabel: String?,
    actions: TransportActions,
    library: PlayerLibrary?,
    picks: TitlePicks?,
    imageLoader: ImageLoader?,
) {
    val menus = session.menus()
    val tracks = menus.firstOrNull { it.isStream }
    val direct = listOfNotNull(tracks, PlayerMenu.CHAPTERS.takeIf { it in menus })
    val more = menus.filterNot { it.isStream || it == PlayerMenu.CHAPTERS }
    val returnTo = lastMenu?.takeIf { it in menus }
    val moreFocus = remember { FocusRequester() }
    val detailsFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    var restore by remember { mutableStateOf<FocusRequester?>(null) }
    var resume by remember { mutableStateOf(false) }
    val extras by produceState(TitleExtras(), session, library) {
        library?.extras(session.media.item)?.collect { value = it }
    }
    if (overlay == NextOverlay.INFO) {
        PlayerInfoSheet(session, extras, picks, imageLoader) {
            actions.overlay(null)
            restore = playFocus
        }
        return
    }
    if (overlay == NextOverlay.DETAILS) {
        NextPlayerDetails(session, imageLoader) {
            if (resume) session.player.play()
            actions.overlay(null)
            restore = detailsFocus
        }
        return
    }
    val moreOpen = overlay == NextOverlay.MORE
    val now by rememberMinuteTick()
    LaunchedEffect(restore) {
        restore?.requestFocusIfAttached()
        restore = null
    }
    Box(Modifier.fillMaxSize().freshUpAndDown().playerShade()) {
        NextClock(now, Modifier.align(Alignment.TopEnd).padding(top = 38.dp, end = SAFE_X))
        Column(Modifier.align(Alignment.BottomStart).padding(start = SAFE_X, end = SAFE_X, bottom = BUTTONS_BOTTOM)) {
            NowPlaying(session, imageLoader)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val glass = Color.White.copy(alpha = DISC_ALPHA)
                NextPill(
                    "Details",
                    onClick = {
                        resume = session.player.playWhenReady
                        session.player.pause()
                        actions.overlay(NextOverlay.DETAILS)
                    },
                    modifier = Modifier.focusRequester(detailsFocus),
                    background = glass,
                )
                if (skipLabel != null) NextPill(skipLabel, actions.skip, background = glass)
                session.next?.let {
                    val label = if (it.kind == PlexKind.EPISODE) "Next episode" else "Next movie"
                    NextPill(label, actions.next, background = glass)
                }
            }
            NextSeekBar(
                session, preview, actions,
                Modifier.padding(top = 14.dp)
                    .then(if (returnTo == null) Modifier.focusRequester(focus) else Modifier)
                    .focusProperties {
                        up = detailsFocus
                        down = playFocus
                    },
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 5.dp).height(PLAY_BUTTON)
                    .downOpens { actions.overlay(NextOverlay.INFO) }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val playing = session.playing
                RoundButton(
                    if (playing) NextGlyph.PAUSE else NextGlyph.PLAY,
                    if (playing) "Pause" else "Play",
                    actions.toggle,
                    Modifier.focusRequester(playFocus),
                    size = PLAY_BUTTON,
                )
                RoundButton(NextGlyph.STOP, "Stop", actions.stop)
                ChapterButtons(session)
                Spacer(Modifier.weight(1f))
                direct.forEach { menu ->
                    RoundButton(
                        if (menu == tracks) NextGlyph.SUBTITLES else NextGlyph.BOOKMARK,
                        if (menu == tracks && menus.count { it.isStream } > 1) "Audio and subtitles" else menu.label,
                        { actions.open(menu) },
                        if (menu == returnTo) Modifier.focusRequester(focus) else Modifier,
                    )
                }
                if (more.isNotEmpty()) {
                    RoundButton(
                        NextGlyph.MORE_VERTICAL,
                        "More",
                        { actions.overlay(NextOverlay.MORE) },
                        Modifier.focusRequester(moreFocus).then(if (returnTo in more) Modifier.focusRequester(focus) else Modifier),
                        lit = moreOpen,
                    )
                }
            }
        }
        MoreBelow(Modifier.align(Alignment.BottomCenter))
        if (moreOpen) {
            NextMenu(
                items = more,
                label = { it.label },
                onChoose = {
                    actions.overlay(null)
                    actions.open(it)
                },
                onDismiss = {
                    actions.overlay(null)
                    restore = moreFocus
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = SAFE_X, bottom = PLAYER_PANEL_BOTTOM),
            )
        }
    }
}

@Composable
private fun ChapterButtons(session: PlayerSession) {
    val chapters = session.media.chapters
    if (chapters.isEmpty()) {
        RoundButton(NextGlyph.RESTART, "Start over", { session.seek(0) })
        return
    }
    val previous = remember { FocusRequester() }
    RoundButton(NextGlyph.SKIP_BACK, "Previous chapter", {
        session.seek(chapters.lastOrNull { it.startMs < session.position }?.startMs ?: 0L)
    }, Modifier.focusRequester(previous))
    val remaining = chapters.asSequence()
        .filter { it.startMs > session.position && (session.duration <= 0 || it.startMs < session.duration) }
        .take(2).toList()
    if (remaining.isNotEmpty()) {
        RoundButton(NextGlyph.SKIP_FORWARD, "Next chapter", {
            if (remaining.size == 1) previous.requestFocusIfAttached()
            session.seek(remaining.first().startMs)
        })
    }
}

@Composable
private fun NowPlaying(session: PlayerSession, imageLoader: ImageLoader?) {
    val shown = session.media.item.displayItem()
    val tokens = LocalNextTokens.current
    val title = shown.grandparentTitle?.takeIf { shown.kind == PlexKind.EPISODE } ?: shown.title
    val logo = session.media.detail.clearLogo
    if (imageLoader == null || logo == null) {
        BasicText(title, style = NextType.title.copy(color = tokens.screen), maxLines = 2, modifier = Modifier.width(500.dp))
    } else {
        Box(Modifier.size(280.dp, 75.dp), contentAlignment = Alignment.BottomStart) {
            LogoTitle(title, PlexArt(logo, PlexArtSizes.LOGO), NextType.title, imageLoader)
        }
    }
    val episode = shown.episodeLabel
    val facts = if (episode != null) listOf(episode) else {
        listOfNotNull(shown.year?.toString()) + streamFacts(shown.resolution, session.version.video, session.audioLabel)
    }
    if (facts.isNotEmpty()) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            facts.forEach { BasicText(it, style = NextType.item.copy(color = tokens.screen), maxLines = 1) }
        }
    }
    BedtimeStatus(session)
    val plot = shown.summary
    if (!session.playing && !plot.isNullOrBlank()) {
        PlotText(plot, PLOT_LINES, fadeFrom = 0.5f, modifier = Modifier.width(380.dp).padding(top = 8.dp), ink = tokens.dim)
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
            BasicText(playerTime(position), style = NextType.clock.copy(color = if (preview == null) tokens.screen else accent))
            BasicText("−${playerTime(left)}", style = NextType.clock.copy(color = tokens.dim))
        }
        if (preview != null) {
            val delta = position - preview.origin
            val sign = if (delta < 0) "−" else "+"
            BasicText(sign + playbackTime(kotlin.math.abs(delta)), style = NextType.clock.copy(color = accent))
        }
        Spacer(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(KNOB * 2).drawBehind {
                fun fraction(ms: Long) = if (session.duration > 0) (ms.toFloat() / session.duration).coerceIn(0f, 1f) else 0f
                val progress = fraction(position)
                val origin = preview?.let { fraction(it.origin) } ?: progress
                drawChapters(chapters, 1f, tokens.track)
                if (preview != null) drawChapters(chapters, maxOf(origin, progress), accent.copy(alpha = 0.45f))
                drawChapters(chapters, minOf(origin, progress), accent)
                drawCircle(if (focused) tokens.screen else accent, (if (focused) KNOB else BAR).toPx(), Offset(size.width * progress, center.y))
            },
        )
    }
}

internal fun playerTime(ms: Long): String {
    val time = playbackTime(ms)
    return if (ms < 3_600_000) "00:" + time.padStart(5, '0') else time.padStart(8, '0')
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
internal fun RoundButton(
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
    val lowEffects = LocalLowEffects.current
    val scale by animateFloatAsState(if (focused && !lowEffects) 1.08f else 1f, NextMotion.focus(lowEffects), label = "transportFocus")
    Box(
        modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .background(if (accented) LocalAccent.current else Color.White.copy(alpha = DISC_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            NextIcon(glyph, if (accented) tokens.room else tokens.screen, size = if (size == PLAY_BUTTON) 20.dp else 16.dp, filled = accented)
        }
    }
}

internal fun Modifier.playerShade(): Modifier = drawBehind {
    val foot = 270.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)), size.height - foot, size.height))
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), 0f, 90.dp.toPx()))
}
