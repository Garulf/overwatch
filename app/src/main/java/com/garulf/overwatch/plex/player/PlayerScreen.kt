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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.next.player.NextOverlay
import com.garulf.overwatch.next.player.NextPlayerError
import com.garulf.overwatch.next.player.NextTransport
import com.garulf.overwatch.next.player.PickNote
import com.garulf.overwatch.next.player.TransportActions
import com.garulf.overwatch.next.ui.InInterfaceStyle
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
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
    imageLoader: ImageLoader? = null,
    library: PlayerLibrary? = null,
) {
    BackHandler(onBack = exit)
    InInterfaceStyle {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            when {
                error != null -> PlayerError(error, reload, external, exit)
                session == null -> Text("Opening video…", color = Color.White)
                session.failed -> PlayerError("Couldn't play this video.", session::retry, external, exit)
                else -> key(session) {
                    if (!session.ended) VideoSurface(session)
                    Controls(session, next, exit, imageLoader, library)
                }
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
private fun Controls(session: PlayerSession, next: () -> Unit, exit: () -> Unit, imageLoader: ImageLoader?, library: PlayerLibrary?) {
    var visible by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var lastMenu by remember { mutableStateOf<PlayerMenu?>(null) }
    var preview by remember { mutableStateOf<SeekPreview?>(null) }
    var overlay by remember { mutableStateOf<NextOverlay?>(null) }
    fun step(key: KeyEvent) {
        preview = (preview ?: SeekPreview(session.position)).step(key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
    }
    LaunchedEffect(preview, session.ended) {
        val pending = preview ?: return@LaunchedEffect
        if (session.ended) return@LaunchedEffect
        delay(350)
        if (pending.steps != 0) session.seek(pending.target(session.duration))
        preview = null
    }
    val scope = rememberCoroutineScope()
    val picks = remember(library) { library?.let { TitlePicks(scope, it) } }
    val finalCredits = session.inFinalCredits
    val countdown = remember(finalCredits || session.ended) { UpNextCountdown() }
    val marker = session.media.markers.activeSkip(session.position).takeUnless { session.ended }
    val upcoming = session.autoNext?.takeIf {
        session.ended || (finalCredits && session.playing && !visible && menu == null)
    }
    val skipPrompt = marker.takeUnless { finalCredits && session.stopAfterEpisode && !countdown.active }
    val watchCredits = {
        countdown.cancel()
        session.toggleStopAfterEpisode()
    }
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

    fun canAutoHide() = visible && session.playing && menu == null && overlay == null
    if (canAutoHide()) {
        val lastInteraction = interaction
        LaunchedEffect(lastInteraction) {
            delay(5000)
            if (canAutoHide() && lastInteraction == interaction) {
                visible = false
                lastMenu = null
            }
        }
    }
    LaunchedEffect(session.playing) {
        if (!session.playing) visible = true
    }
    LaunchedEffect(visible, panel, marker, upcoming) {
        if (panel == null && upcoming == null && overlay == null) focus.requestFocusIfAttached()
    }
    BackHandler {
        when {
            preview != null -> preview = null
            session.ended -> exit()
            upcoming != null -> watchCredits()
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
            if (session.ended) return@onPreviewKeyEvent false
            interaction++
            if (visible || panel != null) return@onPreviewKeyEvent false
            when (key.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (upcoming != null) return@onPreviewKeyEvent false
                    step(key)
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> Unit
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (skipPrompt != null || upcoming != null) return@onPreviewKeyEvent false
                    toggle()
                }
                else -> return@onPreviewKeyEvent false
            }
            visible = true
            true
        },
    ) {
        when {
            upcoming != null -> UpNext(
                item = upcoming,
                next = next,
                exit = exit,
                watchCredits = if (session.ended) null else watchCredits,
                buffering = !session.ended && session.buffering,
                imageLoader = imageLoader,
                countdown = countdown,
                modifier = Modifier.align(if (session.ended) Alignment.Center else Alignment.BottomEnd),
            )
            session.ended -> Unit
            panel != null -> OptionsPanel(session, panel) { menu = null }
            visible && interfaceStyle() == InterfaceStyle.NEXT -> NextTransport(
                session, focus, lastMenu, preview, overlay,
                skipLabel = skipLabel.takeIf { marker != null },
                actions = TransportActions(
                    toggle = toggle,
                    step = ::step,
                    open = {
                        lastMenu = it
                        menu = it
                    },
                    overlay = { overlay = it },
                    stop = exit,
                    skip = { marker?.let { session.seek(it.endMs) } },
                    next = next,
                ),
                library = library,
                picks = picks,
                imageLoader = imageLoader,
            )
            visible -> Transport(
                session, focus, lastMenu, toggle, preview, ::step,
                open = { lastMenu = it; menu = it },
                skipLabel = skipLabel.takeIf { marker != null },
                skip = { marker?.let { session.seek(it.endMs) } },
                next = next,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            skipPrompt != null -> SkipButton(
                skipLabel, Modifier.align(Alignment.BottomEnd).padding(36.dp).focusRequester(focus),
            ) { session.seek(skipPrompt.endMs) }
            else -> Box(Modifier.fillMaxSize().focusRequester(focus).focusable())
        }
        if (picks != null) PickNote(picks, Modifier.align(Alignment.TopEnd))
        session.message?.let {
            Text(it, color = Color.White, modifier = Modifier.padding(32.dp).background(OverwatchColors.Band).padding(12.dp))
        }
    }
}

@Composable
private fun Transport(
    session: PlayerSession,
    focus: FocusRequester,
    lastMenu: PlayerMenu?,
    toggle: () -> Unit,
    preview: SeekPreview?,
    step: (KeyEvent) -> Unit,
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
                val end = com.garulf.overwatch.plex.play.finishTime(session.duration, preview?.target(session.duration) ?: session.position, session.speed)
                Text(listOfNotNull(session.playingNow, session.version.label, end?.let { "Ends at $it" }).joinToString("   ·   "), color = OverwatchColors.Soft, fontSize = 13.sp, maxLines = 1)
                Text(
                    session.media.item.videoTitle, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (skipLabel != null) SkipButton(skipLabel, onClick = skip)
        }
        SeekBar(session, preview, step, if (target == null) Modifier.focusRequester(focus) else Modifier, toggle)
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

/** What the player is doing right now: loading, or the quality it plays at. */
internal val PlayerSession.playingNow: String
    get() = when {
        buffering -> "Buffering…"
        quality == Quality.ORIGINAL -> "Direct Play"
        else -> quality.label
    }

@Composable
internal fun BedtimeStatus(session: PlayerSession) {
    val countdown by session.sleepTimer.countdown.collectAsStateWithLifecycle()
    val minutes = countdown?.takeIf { it.profile == session.profile }?.minutesLeft
    if (minutes == null && !session.stopAfterEpisode) return
    val status = listOfNotNull(
        minutes?.let { "Sleep in $it min" },
        (if (session.media.item.kind == com.garulf.overwatch.plex.PlexKind.MOVIE) "Stopping after this movie" else "Stopping after this episode").takeIf { session.stopAfterEpisode },
    )
    Text(status.joinToString("   ·   "), color = LocalAccent.current, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

/** Left and right scrub, OK plays or pauses. */
internal fun Modifier.seekKeys(step: (KeyEvent) -> Unit, toggle: () -> Unit): Modifier = this
    .onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode != KeyEvent.KEYCODE_DPAD_LEFT && key.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
            return@onPreviewKeyEvent false
        }
        if (key.action == KeyEvent.ACTION_DOWN) step(key)
        true
    }
    .semantics { contentDescription = "Seek, left or right. OK to play or pause." }
    .clickable(indication = null, interactionSource = null, onClick = toggle)

@Composable
private fun SeekBar(session: PlayerSession, preview: SeekPreview?, step: (KeyEvent) -> Unit, modifier: Modifier, toggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val position = preview?.target(session.duration) ?: session.position
    val progress = if (session.duration > 0) (position.toFloat() / session.duration).coerceIn(0f, 1f) else 0f
    val accent = LocalAccent.current
    Row(
        modifier.fillMaxWidth().height(48.dp)
            .onFocusChanged { focused = it.isFocused }
            .seekKeys(step, toggle),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(playbackTime(position), color = if (preview == null) Color.White else accent, fontSize = 14.sp)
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
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextPill(text, onClick, modifier)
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
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextPlayerError(message, retry, external, exit, focus)
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(message, color = Color.White, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap * 2)) {
            PlayerIconButton(PlayerIcons.Restart, "Try again", Modifier.focusRequester(focus), retry)
            PlayerIconButton(PlayerIcons.OpenExternal, "Open in Plex app", onClick = external)
            PlayerIconButton(PlayerIcons.Back, "Back", onClick = exit)
        }
    }
}
