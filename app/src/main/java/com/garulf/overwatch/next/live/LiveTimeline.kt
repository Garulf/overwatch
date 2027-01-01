package com.garulf.overwatch.next.live

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.section.CONTENT_X
import com.garulf.overwatch.next.section.CardPlace
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.sectionCardTag
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.plex.live.HALF_HOUR_MS
import com.garulf.overwatch.plex.live.LiveUiState
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.ui.theme.LocalAccent

/** How much of the guide fits beside the channel names at once. */
internal const val WINDOW_MS = 6 * HALF_HOUR_MS

private const val FOCUS_ATTEMPTS = 20
private const val ABOUT_LINES = 2
private const val READING_LINES = 8
private val TOP = 76.dp
private val ROW = 38.dp
private val OPEN_ROW = 114.dp
private val READING_ROW = 216.dp
private val NAME = 150.dp
private val TIMELINE = 660.dp
private val GAP = 2.dp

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
 * Every channel's day, one thin row each. The focused row opens to tell about the programme under the cursor.
 * OK on a later programme opens the row further, for the whole description.
 * A row is a single focus target and the cursor is a time, so moving between channels stays at the same hour.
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
    onWatch: (LiveTile) -> Unit,
    onHold: (LiveTile) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var seenMs by rememberSaveable { mutableLongStateOf(nowMs) }
    var window by rememberSaveable { mutableLongStateOf(fromMs) }
    var reading by remember { mutableStateOf(false) }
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

    Column(Modifier.padding(start = CONTENT_X, end = SAFE_X, top = TOP)) {
        Hours(start)
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = READING_ROW), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(tiles, key = { _, tile -> tile.key }) { index, tile ->
                val day = remember(state.schedule[tile.key], fromMs, untilMs) { slots(state.schedule[tile.key].orEmpty(), fromMs, untilMs) }
                val slot = day.firstOrNull { at in it } ?: day.first()
                TimelineRow(
                    tile = tile,
                    day = day,
                    picked = slot,
                    start = start,
                    nowMs = nowMs,
                    reading = reading,
                    nav = nav,
                    edges = Modifier.focusProperties {
                        if (index == 0) up = FocusRequester.Cancel
                        if (index == tiles.lastIndex) down = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    },
                    onFocused = {
                        place.moveTo(tile.key, index)
                        reading = false
                    },
                    onStep = { forward ->
                        reading = false
                        val next = day.getOrNull(day.indexOf(slot) + if (forward) 1 else -1)
                        when {
                            next != null -> {
                                picked = pickOf(next, nowMs)
                                window = windowFor(cursorTime(picked, nowMs, fromMs, untilMs), start, fromMs, untilMs)
                            }
                            !forward -> nav.focusRail()
                        }
                    },
                    onPick = { if (nowMs in slot) onWatch(tile) else reading = !reading && slot.programme != null },
                    onHold = { onHold(tile) },
                )
            }
        }
    }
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
    reading: Boolean,
    nav: SectionNav,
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
            .then(if (focused && reading) Modifier.heightIn(OPEN_ROW, READING_ROW) else Modifier.height(if (focused) OPEN_ROW else ROW))
            .background(if (focused) tokens.seat else tokens.seat.copy(alpha = 0f), RoundedCornerShape(9.dp)),
    ) {
        Row(Modifier.height(ROW), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                listOfNotNull(tile.channel.number, tile.channel.title).joinToString("  "),
                style = NextType.action.copy(color = if (focused || tile.favorite) tokens.screen else tokens.dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(NAME).padding(horizontal = 12.dp),
            )
            Box(Modifier.width(TIMELINE).fillMaxHeight()) {
                day.filter { it.endMs > start && it.startMs < start + WINDOW_MS }.forEach { slot ->
                    SlotCell(slot, start, lit = focused && slot == picked)
                }
                val underCursor = focused && nowMs in picked
                if (nowMs in start until start + WINDOW_MS && !underCursor) {
                    Spacer(Modifier.offset(x = across(nowMs, start)).width(2.dp).fillMaxHeight().background(LocalAccent.current))
                }
            }
        }
        if (focused) About(picked, if (reading) READING_LINES else ABOUT_LINES)
    }
}

private fun across(ms: Long, start: Long) = TIMELINE * ((ms - start).toFloat() / WINDOW_MS)

@Composable
private fun SlotCell(slot: Slot, start: Long, lit: Boolean) {
    val tokens = LocalNextTokens.current
    val left = across(maxOf(slot.startMs, start), start)
    val right = across(minOf(slot.endMs, start + WINDOW_MS), start)
    Box(
        Modifier
            .offset(x = left)
            .width((right - left - GAP).coerceAtLeast(GAP))
            .fillMaxHeight()
            .padding(vertical = 3.dp)
            .background(if (lit) LocalAccent.current else tokens.line, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            slot.programme?.heading ?: NO_SCHEDULE,
            style = NextType.body.copy(color = if (lit) tokens.room else if (slot.programme == null) tokens.dim else tokens.screen),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun About(slot: Slot, lines: Int) {
    val tokens = LocalNextTokens.current
    val programme = slot.programme
    val clockTime = rememberClockTime()
    Column(Modifier.padding(start = NAME, end = 16.dp, top = 6.dp, bottom = 12.dp)) {
        val line = if (programme == null) NO_SCHEDULE else listOfNotNull(programme.times(clockTime), programme.detail).joinToString("  ")
        BasicText(line, style = NextType.action.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis)
        programme?.summary?.let {
            BasicText(it, style = NextType.body.copy(color = tokens.dim), maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
    }
}
