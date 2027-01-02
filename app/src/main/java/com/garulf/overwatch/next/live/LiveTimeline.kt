package com.garulf.overwatch.next.live

import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.ImageLoader
import com.garulf.overwatch.cameras.ui.VideoScreen
import com.garulf.overwatch.next.section.CONTENT_X
import com.garulf.overwatch.next.section.CardPlace
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.sectionCardTag
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.LogoTile
import com.garulf.overwatch.plex.live.HALF_HOUR_MS
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveUiState
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.player.LivePreview
import com.garulf.overwatch.ui.theme.LocalAccent

/** How much of the guide fits beside the channel names at once. */
internal const val WINDOW_MS = 6 * HALF_HOUR_MS

private const val FADE_MS = 300
private const val FOCUS_ATTEMPTS = 20
internal const val ABOUT_LINES = 3
private const val LATER_ALPHA = 0.55f
private val TOP = 80.dp
private val PREVIEW = 130.dp
private val PICTURE = DpSize(208.dp, 117.dp)
private val ROW = 46.dp
private val LOGO = DpSize(60.dp, 34.dp)
private val NAME = 176.dp
private val TIMELINE = 648.dp
private val GAP = 2.dp
private val CELL_INSET = 3.dp
private val NOW_LINE = 2.dp

/** A stretch of one channel's day. [programme] is null where Plex has no schedule. */
internal data class Slot(val startMs: Long, val endMs: Long, val programme: Programme?) {
    operator fun contains(ms: Long) = ms in startMs until endMs
}

/** The day from [fromMs] to [untilMs] without holes: where nothing is known there is an empty slot. */
internal fun slots(programmes: List<Programme>, fromMs: Long, untilMs: Long): List<Slot> = buildList {
    var at = fromMs
    for (programme in programmes) {
        val start = maxOf(programme.startMs, at)
        val end = minOf(programme.endMs, untilMs)
        if (end <= start) continue
        if (start > at) add(Slot(at, start, null))
        add(Slot(start, end, programme))
        at = end
    }
    if (at < untilMs) add(Slot(at, untilMs, null))
}

/** Where the window has to start so that [cursorMs] is in it, moving no more than it must. */
internal fun windowFor(cursorMs: Long, current: Long, fromMs: Long, untilMs: Long): Long = when {
    cursorMs < current -> cursorMs - (cursorMs - fromMs) % HALF_HOUR_MS
    cursorMs >= current + WINDOW_MS -> cursorMs - (cursorMs - fromMs) % HALF_HOUR_MS
    else -> current
}.coerceIn(fromMs, maxOf(fromMs, untilMs - WINDOW_MS))

/** The time the guide is on: the one that was [picked], or now when nothing is picked or it has left the guide. */
internal fun cursorTime(picked: Long?, nowMs: Long, fromMs: Long, untilMs: Long): Long =
    (picked?.takeIf { it >= fromMs } ?: nowMs).coerceIn(fromMs, untilMs - 1)

/** What to pick to be on [slot]. On what is on now nothing is picked, so the guide moves along with the clock. */
internal fun pickOf(slot: Slot, nowMs: Long): Long? = slot.startMs.takeUnless { nowMs in slot }

/**
 * A TV guide: the picked programme on top, the hours under it and a row for each channel.
 * A row is a single focus target and the cursor is a time, so moving between channels stays at the same hour.
 * [fill] loads the schedule of a row that is on the screen, and [preview] plays the channel while the cursor is on now.
 */
@Composable
internal fun LiveTimeline(
    state: LiveUiState,
    tiles: List<LiveTile>,
    fromMs: Long,
    untilMs: Long,
    nowMs: Long,
    nav: SectionNav,
    place: CardPlace,
    overlayOpen: Boolean,
    imageLoader: ImageLoader,
    preview: LivePreview?,
    fill: suspend (LiveChannel) -> Unit,
    onWatch: (LiveTile) -> Unit,
    onLater: (Programme) -> Unit,
    onHold: (LiveTile) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var seenMs by rememberSaveable { mutableLongStateOf(nowMs) }
    var window by rememberSaveable { mutableLongStateOf(fromMs) }
    val at = cursorTime(picked, nowMs, fromMs, untilMs)
    val start = windowFor(at, window, fromMs, untilMs)
    val list = rememberLazyListState()
    val entries by rememberUpdatedState(tiles)
    val target = { place.entryIn(entries) }
    SideEffect { nav.target = target }
    LaunchedEffect(nowMs) {
        if (picked?.let { it in seenMs..nowMs } == true) picked = null
        seenMs = nowMs
    }

    LaunchedEffect(nav.cards.waiting, overlayOpen, tiles) {
        if (!nav.cards.waiting || overlayOpen) return@LaunchedEffect
        val wanted = target() ?: return@LaunchedEffect
        list.scrollToItem(entries.indexOf(wanted).coerceAtLeast(0))
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (nav.cards.requestCard(wanted)) return@LaunchedEffect
        }
    }

    val highlighted = place.entryIn(tiles)?.channel?.takeIf { picked == null && !overlayOpen }
    LifecycleResumeEffect(preview, highlighted) {
        preview?.show(highlighted)
        onPauseOrDispose { preview?.stop() }
    }

    Column(Modifier.padding(start = CONTENT_X, end = SAFE_X, top = TOP)) {
        place.entryIn(tiles)?.let { tile ->
            Preview(tile, state.schedule[tile.key].orEmpty().firstOrNull { it.isOn(at) }, nowMs, imageLoader, preview)
        }
        Hours(start)
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = ROW), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(tiles, key = { _, tile -> tile.key }) { index, tile ->
                LaunchedEffect(tile.key, fromMs) { fill(tile.channel) }
                val day = remember(state.schedule[tile.key], fromMs, untilMs) { slots(state.schedule[tile.key].orEmpty(), fromMs, untilMs) }
                val slot = day.firstOrNull { at in it } ?: day.first()
                TimelineRow(
                    tile = tile,
                    day = day,
                    picked = slot,
                    start = start,
                    nowMs = nowMs,
                    nav = nav,
                    imageLoader = imageLoader,
                    edges = Modifier.focusProperties {
                        if (index == 0) up = FocusRequester.Cancel
                        if (index == tiles.lastIndex) down = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    },
                    onFocused = { place.moveTo(tile.key, index) },
                    onStep = { forward ->
                        val next = day.getOrNull(day.indexOf(slot) + if (forward) 1 else -1)
                        when {
                            next != null -> {
                                picked = pickOf(next, nowMs)
                                window = windowFor(cursorTime(picked, nowMs, fromMs, untilMs), start, fromMs, untilMs)
                            }
                            !forward -> nav.focusRail()
                        }
                    },
                    onPick = { if (nowMs in slot) onWatch(tile) else slot.programme?.takeIf { it.startMs > nowMs }?.let(onLater) },
                    onHold = { onHold(tile) },
                )
            }
        }
    }
}

/** What the picked programme is about. Without one it is about the channel. */
@Composable
private fun Preview(tile: LiveTile, programme: Programme?, nowMs: Long, imageLoader: ImageLoader, preview: LivePreview?) {
    val tokens = LocalNextTokens.current
    val clockTime = rememberClockTime()
    val channel = listOfNotNull(tile.channel.number, tile.channel.title, "Favorite".takeIf { tile.favorite }).joinToString("  ")
    Row(Modifier.fillMaxWidth().height(PREVIEW), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            BasicText(channel, style = NextType.action.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                programme?.heading ?: tile.channel.title,
                style = NextType.row.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val line = if (programme == null) tile.unknown else listOfNotNull(programme.times(clockTime), programme.detail).joinToString("  ")
            BasicText(line, style = NextType.action.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis)
            programme?.summary?.let {
                BasicText(it, style = NextType.body.copy(color = tokens.dim), maxLines = ABOUT_LINES, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.size(PICTURE).clip(RoundedCornerShape(9.dp)).background(tokens.line)) {
            val logo = tile.channel.logo
            if (programme?.picture == null && logo != null) {
                LogoTile(logo, PICTURE, imageLoader, Modifier.fillMaxSize())
            } else {
                CardPicture(programme?.picture, programme?.heading ?: tile.channel.title, imageLoader)
            }
            if (preview != null) PreviewVideo(preview)
            if (programme != null && programme.isOn(nowMs)) {
                Spacer(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth(programme.progress(nowMs)).height(3.dp).background(LocalAccent.current),
                )
            }
        }
    }
}

/** Lies over the artwork and can't be seen until there is a frame to show. */
@Composable
private fun PreviewVideo(preview: LivePreview) {
    val context = LocalContext.current
    val video = remember(preview) { TextureView(context) }
    val screen = remember(video) { VideoScreen(video) }
    val running = preview.running
    SideEffect { video.keepScreenOn = running }
    DisposableEffect(preview, screen) {
        preview.open(screen)
        onDispose(preview::close)
    }
    val visible = preview.visible != null
    val fade by animateFloatAsState(if (visible) 1f else 0f, tween(FADE_MS), label = "preview")
    screen.Picture(Modifier.fillMaxSize().graphicsLayer { alpha = if (visible) fade else 0f }.background(Color.Black))
}

@Composable
private fun Hours(start: Long) {
    val dim = LocalNextTokens.current.dim
    val clockTime = rememberClockTime()
    Row(Modifier.padding(start = NAME, bottom = 6.dp)) {
        repeat((WINDOW_MS / HALF_HOUR_MS).toInt()) { step ->
            BasicText(
                clockTime(start + step * HALF_HOUR_MS),
                style = NextType.meta.copy(color = dim),
                modifier = Modifier.width(TIMELINE * HALF_HOUR_MS.toFloat() / WINDOW_MS.toFloat()),
            )
        }
    }
}

@Composable
private fun TimelineRow(
    tile: LiveTile,
    day: List<Slot>,
    picked: Slot,
    start: Long,
    nowMs: Long,
    nav: SectionNav,
    imageLoader: ImageLoader,
    edges: Modifier,
    onFocused: () -> Unit,
    onStep: (forward: Boolean) -> Unit,
    onPick: () -> Unit,
    onHold: () -> Unit,
) {
    val tokens = LocalNextTokens.current
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    DisposableEffect(tile.key, nav) {
        nav.cards.cards[tile.key] = requester
        onDispose { nav.cards.cards.remove(tile.key, requester) }
    }
    Column(
        Modifier
            .testTag(sectionCardTag(tile.key))
            .focusRequester(requester)
            .then(edges)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    nav.cards.card = tile.key
                    onFocused()
                } else if (nav.cards.card == tile.key) {
                    nav.cards.card = null
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.key != Key.DirectionLeft && event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) onStep(event.key == Key.DirectionRight)
                true
            }
            .combinedClickable(interactionSource = null, indication = null, onClick = onPick, onLongClick = onHold)
            .fillMaxWidth()
            .height(ROW)
            .background(if (focused) tokens.seat else tokens.seat.copy(alpha = 0f), RoundedCornerShape(9.dp)),
    ) {
        Row(Modifier.height(ROW), verticalAlignment = Alignment.CenterVertically) {
            ChannelCell(tile, focused, imageLoader)
            Box(Modifier.width(TIMELINE).fillMaxHeight()) {
                day.filter { it.endMs > start && it.startMs < start + WINDOW_MS }.forEach { slot ->
                    SlotCell(slot, start, nowMs, lit = focused && slot == picked, unknown = tile.unknown)
                }
            }
        }
    }
}

private fun across(ms: Long, start: Long) = TIMELINE * ((ms - start).toFloat() / WINDOW_MS)

@Composable
private fun ChannelCell(tile: LiveTile, focused: Boolean, imageLoader: ImageLoader) {
    val tokens = LocalNextTokens.current
    Row(Modifier.width(NAME).padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        tile.channel.logo?.let { LogoTile(it, LOGO, imageLoader, Modifier.size(LOGO).clip(RoundedCornerShape(6.dp))) }
        Column(Modifier.weight(1f)) {
            val color = if (focused || tile.favorite) tokens.screen else tokens.dim
            tile.channel.number?.let { BasicText(it, style = NextType.meta.copy(color = tokens.dim), maxLines = 1) }
            BasicText(
                tile.channel.title,
                style = NextType.meta.copy(color = color),
                maxLines = if (tile.channel.number == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Runs through the gaps between the rows. The picked programme has the accent as its background, so there it is [onAccent]. */
private fun DrawScope.nowLine(x: Dp, accent: Color, onAccent: Color?) {
    val inset = CELL_INSET.toPx()
    val width = NOW_LINE.toPx()
    drawRect(accent, Offset(x.toPx(), -inset), Size(width, size.height + 2 * inset))
    if (onAccent != null) drawRect(onAccent, Offset(x.toPx(), 0f), Size(width, size.height))
}

@Composable
private fun SlotCell(slot: Slot, start: Long, nowMs: Long, lit: Boolean, unknown: String) {
    val tokens = LocalNextTokens.current
    val clockTime = rememberClockTime()
    val left = across(maxOf(slot.startMs, start), start)
    val right = across(minOf(slot.endMs, start + WINDOW_MS), start)
    val accent = LocalAccent.current
    val onNow = nowMs in slot
    val line = if (onNow && nowMs >= start) across(nowMs, start) - left else null
    Box(
        Modifier
            .offset(x = left)
            .width((right - left - GAP).coerceAtLeast(GAP))
            .fillMaxHeight()
            .padding(vertical = CELL_INSET)
            .background(if (lit) accent else if (onNow) tokens.line else tokens.line.copy(alpha = LATER_ALPHA), RoundedCornerShape(6.dp))
            .drawBehind { if (line != null) nowLine(line, accent, onAccent = tokens.room.takeIf { lit }) }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column {
            BasicText(
                slot.programme?.heading ?: unknown,
                style = NextType.body.copy(color = if (lit) tokens.room else if (slot.programme == null) tokens.dim else tokens.screen),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            slot.programme?.let {
                BasicText(
                    it.times(clockTime),
                    style = NextType.meta.copy(color = if (lit) tokens.room else tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
