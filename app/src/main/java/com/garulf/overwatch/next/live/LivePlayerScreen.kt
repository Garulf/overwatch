package com.garulf.overwatch.next.live

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.player.BUTTONS_BOTTOM
import com.garulf.overwatch.next.player.NextPlayerColumn
import com.garulf.overwatch.next.player.NextPlayerPanels
import com.garulf.overwatch.next.player.PLAY_BUTTON
import com.garulf.overwatch.next.player.RoundButton
import com.garulf.overwatch.next.player.playerShade
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.LogoTile
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextListRow
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.live.player.TrackChoice
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.delay

private const val STRIP_MS = 4_000L
private const val CONTROLS_MS = 5_000L
private const val GLASS_ALPHA = 0.14f
private val LOGO = DpSize(96.dp, 54.dp)
private val PROGRESS = 3.dp

private enum class LivePanel { NONE, STRIP, CONTROLS, TRACKS }

/** A live channel over the whole screen. Up and Down change channel, and OK opens the controls. */
@Composable
internal fun LivePlayerScreen(session: LiveSession, imageLoader: ImageLoader?, exit: () -> Unit) {
    var panel by remember { mutableStateOf(LivePanel.STRIP) }
    var touched by remember { mutableIntStateOf(0) }
    val video = remember { FocusRequester() }
    val failure = session.dial.failure
    val open = panel == LivePanel.CONTROLS || panel == LivePanel.TRACKS

    LaunchedEffect(session.dial.channel) { if (!open) panel = LivePanel.STRIP }
    LaunchedEffect(panel, session.dial.channel, session.playing, touched) {
        when {
            panel == LivePanel.STRIP -> delay(STRIP_MS)
            panel == LivePanel.CONTROLS && session.playing -> delay(CONTROLS_MS)
            else -> return@LaunchedEffect
        }
        panel = LivePanel.NONE
    }
    LaunchedEffect(open, failure) { if (!open && failure == null) video.requestFocusIfAttached() }
    BackHandler {
        when {
            failure != null -> exit()
            panel == LivePanel.TRACKS -> panel = LivePanel.CONTROLS
            panel == LivePanel.CONTROLS -> panel = LivePanel.NONE
            else -> exit()
        }
    }
    NextScreen {
        Box(
            Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                touched++
                if (open && failure == null) return@onPreviewKeyEvent false
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> session.dial.step(1)
                    KeyEvent.KEYCODE_DPAD_DOWN -> session.dial.step(-1)
                    else -> {
                        if (failure != null) return@onPreviewKeyEvent false
                        panel = when (key.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> LivePanel.STRIP
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU -> LivePanel.CONTROLS
                            else -> return@onPreviewKeyEvent false
                        }
                    }
                }
                true
            },
        ) {
            LiveVideo(session)
            Box(Modifier.size(1.dp).focusRequester(video).focusable())
            when {
                failure != null -> {
                    LiveProblem(failure, retry = session.dial::start, next = { session.dial.step(1) }, exit)
                    NowPlaying(session, imageLoader)
                }
                panel == LivePanel.NONE -> Unit
                panel == LivePanel.TRACKS -> TrackPanel(session) { panel = LivePanel.CONTROLS }
                else -> NowPlaying(session, imageLoader) {
                    if (panel == LivePanel.CONTROLS) Controls(session, tracks = { panel = LivePanel.TRACKS }, exit)
                }
            }
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun LiveVideo(session: LiveSession) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                player = session.player
            }
        },
        modifier = Modifier.fillMaxSize(),
        onReset = null,
        onRelease = { it.player = null },
        update = { it.keepScreenOn = session.playing && session.dial.failure == null },
    )
}

/** What [channel] shows from now on. It is empty until the channel's own schedule is there. */
@Composable
private fun programmesOn(session: LiveSession, channel: LiveChannel, nowMs: Long): List<Programme> {
    val found by produceState(channel.id to emptyList<Programme>(), channel, guideStart(nowMs)) {
        value = channel.id to session.programmes(channel, nowMs)
    }
    return found.takeIf { it.first == channel.id }?.second.orEmpty()
}

@Composable
private fun NowPlaying(session: LiveSession, imageLoader: ImageLoader?, buttons: @Composable () -> Unit = {}) {
    val tokens = LocalNextTokens.current
    val tick by rememberMinuteTick()
    val now = tick.toEpochMilli()
    val clockTime = rememberClockTime()
    val channel = session.dial.channel
    val programmes = programmesOn(session, channel, now)
    val current = programmes.firstOrNull { it.isOn(now) }
    val next = programmes.firstOrNull { it.startMs > now }
    Box(Modifier.fillMaxSize().playerShade()) {
        NextClock(tick, Modifier.align(Alignment.TopEnd).padding(top = 38.dp, end = SAFE_X))
        Column(Modifier.align(Alignment.BottomStart).padding(start = SAFE_X, end = SAFE_X, bottom = BUTTONS_BOTTOM)) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                val logo = channel.logo
                if (logo != null && imageLoader != null) LogoTile(logo, LOGO, imageLoader, Modifier.size(LOGO).clip(RoundedCornerShape(9.dp)))
                Column(Modifier.weight(1f)) {
                    Line(listOfNotNull(channel.number, channel.title).joinToString("  "), NextType.item.copy(color = tokens.dim))
                    Line(current?.heading ?: NO_SCHEDULE, NextType.title.copy(color = tokens.screen))
                    current?.let {
                        Line(listOfNotNull(it.times(clockTime), it.detail).joinToString("  "), NextType.item.copy(color = tokens.screen))
                    }
                    next?.let { Line("Next at ${clockTime(it.startMs)}: ${it.heading}", NextType.action.copy(color = tokens.dim)) }
                    SleepStatus(session)
                }
            }
            current?.let { ProgrammeProgress(it.progress(now)) }
            buttons()
        }
    }
}

@Composable
private fun Line(text: String, style: TextStyle) {
    BasicText(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
}

@Composable
private fun SleepStatus(session: LiveSession) {
    val countdown by session.sleepTimer.countdown.collectAsStateWithLifecycle()
    val minutes = countdown?.takeIf { it.profile == session.profile }?.minutesLeft ?: return
    Line("Sleep in $minutes min", NextType.action.copy(color = LocalAccent.current))
}

@Composable
private fun ProgrammeProgress(progress: Float) {
    val track = LocalNextTokens.current.track
    val accent = LocalAccent.current
    Spacer(
        Modifier.padding(top = 14.dp).fillMaxWidth().height(PROGRESS).drawBehind {
            drawLine(track, Offset(0f, center.y), Offset(size.width, center.y), size.height)
            drawLine(accent, Offset(0f, center.y), Offset(size.width * progress, center.y), size.height)
        },
    )
}

@Composable
private fun Controls(session: LiveSession, tracks: () -> Unit, exit: () -> Unit) {
    val play = remember { FocusRequester() }
    LaunchedEffect(Unit) { play.requestFocusIfAttached() }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).height(PLAY_BUTTON).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val playing = session.playing
        RoundButton(
            if (playing) NextGlyph.PAUSE else NextGlyph.PLAY,
            if (playing) "Pause" else "Play",
            session::toggle,
            Modifier.focusRequester(play),
            size = PLAY_BUTTON,
        )
        RoundButton(NextGlyph.STOP, "Stop", exit)
        if (session.behind) {
            NextPill(
                "Back to live",
                onClick = {
                    play.requestFocusIfAttached()
                    session.backToLive()
                },
                background = Color.White.copy(alpha = GLASS_ALPHA),
            )
        }
        Spacer(Modifier.weight(1f))
        if (session.audio.isNotEmpty() || session.subtitles.isNotEmpty()) RoundButton(NextGlyph.SUBTITLES, "Audio and subtitles", tracks)
    }
}

@Composable
private fun TrackPanel(session: LiveSession, close: () -> Unit) {
    val columns = listOf("Audio" to session.audio, "Subtitles" to session.subtitles).filter { it.second.isNotEmpty() }
    LaunchedEffect(columns.isEmpty()) { if (columns.isEmpty()) close() }
    NextPlayerPanels {
        columns.forEachIndexed { index, (title, choices) ->
            NextPlayerColumn(title) { TrackRows(choices, initialFocus = index == 0, close) }
        }
    }
}

@Composable
private fun TrackRows(choices: List<TrackChoice>, initialFocus: Boolean, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    val selected = choices.indexOfFirst { it.selected }.coerceAtLeast(0)
    LaunchedEffect(Unit) { if (initialFocus) focus.requestFocusIfAttached() }
    choices.forEachIndexed { index, choice ->
        NextListRow(
            choice.label,
            onClick = {
                choice.choose()
                close()
            },
            modifier = if (index == selected) Modifier.focusRequester(focus) else Modifier,
            checked = choice.selected,
        )
    }
}

@Composable
private fun LiveProblem(message: String, retry: () -> Unit, next: () -> Unit, exit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            BasicText(message, style = NextType.row.copy(color = LocalNextTokens.current.screen))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NextPill("Try again", retry, Modifier.focusRequester(focus))
                NextPill("Next channel", next)
                NextPill("Back", exit)
            }
        }
    }
}
