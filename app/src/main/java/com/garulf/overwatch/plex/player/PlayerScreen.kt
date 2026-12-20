package com.garulf.overwatch.plex.player

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

@Composable
internal fun PlayerScreen(
    session: PlayerSession?,
    error: String?,
    reload: () -> Unit,
    next: () -> Unit,
    external: () -> Unit,
    exit: () -> Unit,
) {
    BackHandler(onBack = exit)
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        when {
            error != null -> PlayerError(error, reload, external, exit)
            session == null -> Text("Opening video…", color = Color.White)
            session.failed -> PlayerError("Couldn't play this video.", session::retry, external, exit)
            session.ended -> session.autoNext?.let { UpNext(it, next, exit) }
            else -> key(session) {
                VideoSurface(session)
                Controls(session, next, exit)
            }
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun VideoSurface(session: PlayerSession) {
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
        update = { it.keepScreenOn = session.playing },
    )
}

@Composable
private fun Controls(session: PlayerSession, next: () -> Unit, exit: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var lastMenu by remember { mutableStateOf<PlayerMenu?>(null) }
    val marker = session.media.markers.activeSkip(session.position)
    val context = androidx.compose.ui.platform.LocalContext.current
    val automatic = remember(session) {
        val preferences = context.playbackPreferences()
        AutomaticSkips { preferences.getBoolean(it, false) }
    }
    LaunchedEffect(marker, session.playing) {
        automatic.target(marker, session.playing)?.let(session::seek)
    }
    val skipLabel = if (marker?.type == "intro") "Skip intro" else "Skip credits"
    val focus = remember { FocusRequester() }
    val panel = menu
    val toggle = { session.player.playWhenReady = !session.player.playWhenReady }

    LaunchedEffect(visible, interaction, panel, session.playing) {
        if (session.playing && visible && panel == null) {
            delay(5000)
            visible = false
            lastMenu = null
        }
    }
    LaunchedEffect(session.playing) {
        if (!session.playing) visible = true
    }
    LaunchedEffect(visible, panel, marker) {
        if (panel == null) focus.requestFocusIfAttached()
    }
    BackHandler {
        when {
            panel != null -> menu = null
            visible -> {
                visible = false
                lastMenu = null
            }
            else -> exit()
        }
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            interaction++
            if (visible || panel != null) return@onPreviewKeyEvent false
            when (key.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> session.seekByKey(key)
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> Unit
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (marker != null) return@onPreviewKeyEvent false
                    toggle()
                }
                else -> return@onPreviewKeyEvent false
            }
            visible = true
            true
        },
    ) {
        when {
            panel != null -> OptionsPanel(session, panel) { menu = null }
            visible -> Transport(
                session, focus, lastMenu, toggle,
                open = { lastMenu = it; menu = it },
                skipLabel = skipLabel.takeIf { marker != null },
                skip = { marker?.let { session.seek(it.endMs) } },
                next = next,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            marker != null -> SkipButton(
                skipLabel, Modifier.align(Alignment.BottomEnd).padding(36.dp).focusRequester(focus),
            ) { session.seek(marker.endMs) }
            else -> Box(Modifier.fillMaxSize().focusRequester(focus).focusable())
        }
        session.message?.let {
            Text(it, color = Color.White, modifier = Modifier.padding(32.dp).background(OverwatchColors.Band).padding(12.dp))
        }
    }
}

private fun PlayerSession.seekByKey(key: KeyEvent) {
    val step = if (key.repeatCount > 5) 60_000L else 10_000L
    seek(if (key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) position - step else position + step)
}

@Composable
private fun Transport(
    session: PlayerSession,
    focus: FocusRequester,
    lastMenu: PlayerMenu?,
    toggle: () -> Unit,
    open: (PlayerMenu) -> Unit,
    skipLabel: String?,
    skip: () -> Unit,
    next: () -> Unit,
    modifier: Modifier,
) {
    val menus = session.menus()
    val target = lastMenu?.takeIf { it in menus }
    val gradient = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f), Color.Black))
    Column(modifier.fillMaxWidth().background(gradient).padding(horizontal = 38.dp, vertical = 30.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                BedtimeStatus(session)
                val quality = if (session.quality == Quality.ORIGINAL) "Direct Play" else session.quality.label
                val info = if (session.buffering) "Buffering…" else quality
                Text(info + "   ·   " + session.version.label, color = OverwatchColors.Soft, fontSize = 13.sp, maxLines = 1)
                Text(
                    session.media.item.videoTitle, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (skipLabel != null) SkipButton(skipLabel, onClick = skip)
        }
        SeekBar(session, if (target == null) Modifier.focusRequester(focus) else Modifier, toggle)
        Row(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap)) {
                val playing = session.playing
                PlayerIconButton(
                    if (playing) PlayerIcons.Pause else PlayerIcons.Play, if (playing) "Pause" else "Play", onClick = toggle,
                )
                PlayerIconButton(PlayerIcons.Restart, "Start over") { session.seek(0) }
                if (session.next != null) PlayerIconButton(PlayerIcons.NextEpisode, "Next episode", onClick = next)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap)) {
                menus.forEach { menu ->
                    val modifier = if (target == menu) Modifier.focusRequester(focus) else Modifier
                    PlayerIconButton(menu.icon, menu.label, modifier) { open(menu) }
                }
            }
        }
    }
}

@Composable
private fun BedtimeStatus(session: PlayerSession) {
    val countdown by session.sleepTimer.countdown.collectAsStateWithLifecycle()
    val minutes = countdown?.takeIf { it.profile == session.profile }?.minutesLeft
    if (minutes == null && !session.stopAfterEpisode) return
    val status = listOfNotNull(
        minutes?.let { "Sleep in $it min" },
        "Stopping after this episode".takeIf { session.stopAfterEpisode },
    )
    Text(status.joinToString("   ·   "), color = LocalAccent.current, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun SeekBar(session: PlayerSession, modifier: Modifier, toggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val progress = if (session.duration > 0) (session.position.toFloat() / session.duration).coerceIn(0f, 1f) else 0f
    val accent = LocalAccent.current
    Row(
        modifier.fillMaxWidth().height(48.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.keyCode != KeyEvent.KEYCODE_DPAD_LEFT && key.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return@onPreviewKeyEvent false
                }
                if (key.action == KeyEvent.ACTION_DOWN) session.seekByKey(key)
                true
            }
            .semantics { contentDescription = "Seek, left or right. OK to play or pause." }
            .clickable(indication = null, interactionSource = null, onClick = toggle),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(playbackTime(session.position), color = Color.White, fontSize = 14.sp)
        Canvas(Modifier.weight(1f).height(18.dp)) {
            val end = Offset(size.width, center.y)
            val handle = Offset(size.width * progress, center.y)
            val width = (if (focused) 6.dp else 4.dp).toPx()
            drawLine(OverwatchColors.Pill, Offset(0f, center.y), end, width, StrokeCap.Round)
            drawLine(accent, Offset(0f, center.y), handle, width, StrokeCap.Round)
            if (session.duration > 0) session.media.chapters.drop(1).forEach {
                drawCircle(Color.White.copy(alpha = 0.7f), 1.5.dp.toPx(), Offset(size.width * it.startMs / session.duration, center.y))
            }
            if (focused) drawCircle(Color.White, 7.dp.toPx(), handle)
        }
        Text(playbackTime(session.duration), color = Color.White, fontSize = 14.sp)
    }
}

private val ButtonSize = 48.dp
private val ButtonGap = 10.dp
private val GlyphSize = 24.dp

@Composable
private fun PlayerIconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier.size(ButtonSize).onFocusChanged { focused = it.isFocused }
                .background(if (focused) Color.White else OverwatchColors.Card, CircleShape)
                .semantics { contentDescription = label }
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon, if (focused) OverwatchColors.Deep else Color.White)
        }
        Box(Modifier.width(ButtonSize).height(26.dp), contentAlignment = Alignment.BottomCenter) {
            if (focused) {
                Text(
                    label, color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false,
                    modifier = Modifier.wrapContentWidth(unbounded = true).clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun SkipButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val tint = if (focused) OverwatchColors.Deep else Color.White
    Row(
        modifier.onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else OverwatchColors.Card, RoundedCornerShape(ButtonSize / 2))
            .clickable(onClick = onClick).padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(PlayerIcons.Skip, tint)
        Text(text, color = tint, maxLines = 1, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color) {
    Image(icon, contentDescription = null, modifier = Modifier.size(GlyphSize), colorFilter = ColorFilter.tint(tint))
}

@Composable
private fun PlayerError(message: String, retry: () -> Unit, external: () -> Unit, exit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(message, color = Color.White, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap * 2)) {
            PlayerIconButton(PlayerIcons.Restart, "Try again", Modifier.focusRequester(focus), retry)
            PlayerIconButton(PlayerIcons.OpenExternal, "Open in Plex app", onClick = external)
            PlayerIconButton(PlayerIcons.Back, "Back", onClick = exit)
        }
    }
}

@Composable
internal fun UpNext(item: PlexItem, next: () -> Unit, exit: () -> Unit) {
    val focus = remember { FocusRequester() }
    var remaining by remember { mutableIntStateOf(10) }
    var countdown by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(countdown, lifecycle) {
        if (!countdown) return@LaunchedEffect
        focus.requestFocusIfAttached()
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (remaining > 0) {
                delay(1000)
                remaining--
            }
            countdown = false
            next()
        }
    }
    Column(Modifier.fillMaxWidth().padding(56.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (countdown) "Playing next in $remaining" else "Up next", fontSize = 16.sp, color = LocalAccent.current)
        Text(item.videoTitle, fontSize = 28.sp, color = Color.White, fontWeight = FontWeight.Bold)
        item.summary?.let { Text(it, color = OverwatchColors.Soft, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap * 2)) {
            PlayerIconButton(PlayerIcons.Play, "Play now", Modifier.focusRequester(focus), next)
            PlayerIconButton(PlayerIcons.Back, "Back to show", Modifier.onFocusChanged { if (it.isFocused) countdown = false }, exit)
        }
    }
}
