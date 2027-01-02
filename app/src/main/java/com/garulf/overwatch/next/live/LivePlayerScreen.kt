package com.garulf.overwatch.next.live

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.player.BUTTONS_BOTTOM
import com.garulf.overwatch.next.player.MoreBelow
import com.garulf.overwatch.next.player.NextPlayerColumn
import com.garulf.overwatch.next.player.NextPlayerPanels
import com.garulf.overwatch.next.player.PLAY_BUTTON
import com.garulf.overwatch.next.player.RoundButton
import com.garulf.overwatch.next.player.downOpens
import com.garulf.overwatch.next.player.playerShade
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextMotion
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
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.live.player.TrackChoice
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.delay

private const val STRIP_MS = 4_000L
private const val CONTROLS_MS = 5_000L
private const val CHANNELS_MS = 8_000L
private const val REST_MS = 700L
private const val LIST_SLIDE = 24
private const val GLASS_ALPHA = 0.14f
private val BELOW_SPINNER = 110.dp
private val LOGO = DpSize(96.dp, 54.dp)

private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

private enum class LivePanel { NONE, STRIP, CHANNELS, CONTROLS, TRACKS, INFO }

/**
 * A live channel over the whole screen. Up and Down open the list of channels, and OK opens the controls.
 * A channel picked in the list plays on OK, or with [changeOnRest] as soon as the list stops on it.
 * What follows on the channel is announced over the picture just before it starts.
 * [complete] adds what the guide leaves out about a programme.
 */
@Composable
internal fun LivePlayerScreen(
    session: LiveSession,
    imageLoader: ImageLoader?,
    changeOnRest: Boolean = false,
    exit: () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
    complete: suspend (Programme) -> Programme = { it },
) {
    val dial = session.dial
    var panel by remember { mutableStateOf(LivePanel.STRIP) }
    var touched by remember { mutableIntStateOf(0) }
    var ownLists by remember { mutableStateOf(listOf(session.opened)) }
    var categories by remember { mutableStateOf(emptyList<LiveList>()) }
    val lists = remember(ownLists, categories) { (ownLists + categories).distinctBy { it.title } }
    var browser by remember { mutableStateOf<ChannelBrowser?>(null) }
    var restedOn by remember { mutableStateOf<LiveChannel?>(null) }
    val video = remember { FocusRequester() }
    val open = panel == LivePanel.CONTROLS || panel == LivePanel.TRACKS || panel == LivePanel.INFO
    val browsing = panel == LivePanel.CHANNELS
    val failure = dial.failure.takeUnless { browsing }
    val upNext = remember(session, dial.channel) {
        val channel = dial.channel
        LiveUpNext(clock) { nowMs -> session.programmes(listOf(channel), nowMs).getValue(channel.id) }
    }
    val watchingLive = panel == LivePanel.NONE && dial.failure == null && session.playing && !session.behind
    val announced = upNext.programme.takeIf { watchingLive }

    LaunchedEffect(session) { ownLists = session.lists() }
    LaunchedEffect(session, browsing) { if (browsing) categories = session.categories() }
    LaunchedEffect(upNext) { upNext.follow() }
    LaunchedEffect(lists) { browser?.lists = lists }
    LaunchedEffect(dial.channel) { if (!open && !(browsing && dial.channel == restedOn)) panel = LivePanel.STRIP }
    LaunchedEffect(panel, dial.channel, session.playing, touched) {
        when {
            panel == LivePanel.STRIP -> delay(STRIP_MS)
            panel == LivePanel.CHANNELS -> delay(CHANNELS_MS)
            panel == LivePanel.CONTROLS && session.playing -> delay(CONTROLS_MS)
            else -> return@LaunchedEffect
        }
        panel = LivePanel.NONE
    }
    LaunchedEffect(browsing, changeOnRest, browser?.steps) {
        val resting = browser?.takeIf { changeOnRest && browsing && it.steps > 0 } ?: return@LaunchedEffect
        delay(REST_MS)
        restedOn = resting.selected
        dial.tune(resting.selected, resting.list.channels)
    }
    LaunchedEffect(open, failure) { if (!open && failure == null) video.requestFocusIfAttached() }

    fun browse() {
        browser = ChannelBrowser(lists, dial.channels, dial.channel)
        restedOn = null
        panel = LivePanel.CHANNELS
    }

    fun pick(from: ChannelBrowser) {
        panel = if (from.selected == dial.channel && dial.failure == null) LivePanel.NONE else LivePanel.STRIP
        dial.tune(from.selected, from.list.channels)
    }

    fun browseWith(key: KeyEvent, channels: ChannelBrowser): Boolean {
        val first = key.repeatCount == 0
        when (key.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> channels.step(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> channels.step(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (first) channels.turn(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) channels.turn(1)
            in OK_KEYS -> if (first) pick(channels)
            else -> return false
        }
        return true
    }

    fun watchWith(key: KeyEvent): Boolean {
        when (key.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> browse()
            else -> {
                if (failure != null) return false
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> panel = LivePanel.STRIP
                    KeyEvent.KEYCODE_MENU, in OK_KEYS -> if (key.repeatCount == 0) panel = LivePanel.CONTROLS
                    else -> return false
                }
            }
        }
        return true
    }

    BackHandler {
        when {
            browsing -> panel = LivePanel.NONE
            failure != null -> exit()
            panel == LivePanel.TRACKS -> panel = LivePanel.CONTROLS
            panel == LivePanel.CONTROLS -> panel = LivePanel.NONE
            announced != null -> upNext.hide()
            else -> exit()
        }
    }
    NextScreen {
        Box(
            Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                touched++
                val channels = browser
                when {
                    browsing && channels != null -> browseWith(key, channels)
                    open && failure == null -> false
                    else -> watchWith(key)
                }
            },
        ) {
            LiveVideo(session)
            Box(Modifier.size(1.dp).focusRequester(video).focusable())
            if (session.reconnecting && failure == null) Reconnecting(Modifier.align(Alignment.Center))
            when {
                failure != null -> {
                    LiveProblem(failure, retry = dial::start, next = { dial.step(1) }, exit)
                    NowPlaying(session, imageLoader)
                }
                panel == LivePanel.NONE || browsing -> Unit
                panel == LivePanel.TRACKS -> TrackPanel(session) { panel = LivePanel.CONTROLS }
                panel == LivePanel.INFO -> {
                    val among = dial.channels.takeIf { it.size > 1 } ?: lists.maxBy { it.channels.size }.channels
                    LiveInfoSheet(session, among, complete, imageLoader, close = { panel = LivePanel.CONTROLS }) { picked ->
                        panel = LivePanel.STRIP
                        dial.tune(picked, among)
                    }
                }
                panel == LivePanel.STRIP -> NowPlaying(session, imageLoader)
                else -> NowPlaying(session, imageLoader) {
                    Controls(session, tracks = { panel = LivePanel.TRACKS }, info = { panel = LivePanel.INFO }, exit)
                }
            }
            val instant = LocalLowEffects.current
            key(upNext) {
                AnimatedVisibility(
                    announced != null,
                    enter = fadeIn(NextMotion.focus(instant)),
                    exit = fadeOut(NextMotion.focus(instant)),
                ) {
                    val programme = remember { announced }
                    if (programme != null) LiveUpNextNotice(programme, upNext, imageLoader)
                }
            }
            AnimatedVisibility(
                browsing,
                enter = fadeIn(NextMotion.focus(instant)) + slideInHorizontally(NextMotion.focus(instant)) { -it / LIST_SLIDE },
                exit = fadeOut(NextMotion.focus(instant)),
            ) {
                browser?.let { LiveChannelList(it, session, imageLoader) }
            }
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun LiveVideo(session: LiveSession) {
    val watching = session.playing && session.dial.failure == null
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
        // Android misses View.keepScreenOn on a view that is there when the window opens.
        modifier = if (watching) Modifier.fillMaxSize().keepScreenOn() else Modifier.fillMaxSize(),
        onReset = null,
        onRelease = { it.player = null },
    )
}

/** What [channel] shows from now on. It is null until the channel's own schedule is there. */
@Composable
internal fun programmesOn(session: LiveSession, channel: LiveChannel, nowMs: Long): List<Programme>? {
    val found by produceState<Pair<String, List<Programme>>?>(null, channel, guideStart(nowMs)) {
        value = channel.id to session.programmes(listOf(channel), nowMs).getValue(channel.id)
    }
    return found?.takeIf { it.first == channel.id }?.second
}

@Composable
private fun NowPlaying(session: LiveSession, imageLoader: ImageLoader?, buttons: (@Composable () -> Unit)? = null) {
    val tokens = LocalNextTokens.current
    val tick by rememberMinuteTick()
    val now = tick.toEpochMilli()
    val clockTime = rememberClockTime()
    val channel = session.dial.channel
    val programmes = programmesOn(session, channel, now).orEmpty()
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
            buttons?.invoke()
        }
        if (buttons != null) MoreBelow(Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun SleepStatus(session: LiveSession) {
    val countdown by session.sleepTimer.countdown.collectAsStateWithLifecycle()
    val minutes = countdown?.takeIf { it.profile == session.profile }?.minutesLeft ?: return
    Line("Sleep in $minutes min", NextType.action.copy(color = LocalAccent.current))
}

@Composable
private fun Controls(session: LiveSession, tracks: () -> Unit, info: () -> Unit, exit: () -> Unit) {
    val play = remember { FocusRequester() }
    LaunchedEffect(Unit) { play.requestFocusIfAttached() }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).height(PLAY_BUTTON).downOpens(info).focusGroup(),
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
private fun Reconnecting(modifier: Modifier) {
    BasicText("Reconnecting", modifier.padding(top = BELOW_SPINNER), style = NextType.row.copy(color = LocalNextTokens.current.screen))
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
