package com.garulf.overwatch.next.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.LogoTile
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val SETTLE_MS = 150L
private const val MINUTE_MS = 60_000L
private const val REACH_UP = 4
private const val REACH_DOWN = 3
private const val PLATE_ALPHA = 0.13f
private const val SHADE_TURN = 0.62f
private val SHADE = 640.dp
private val WIDTH = 398.dp
private val TITLES_TOP = 46.dp
private val TITLES_WIDTH = 560.dp
private val TITLES_FADE = 48.dp
private val TITLE_BEFORE = 120.dp
private val UNDERLINE_ROOM = 6.dp
private val CARD_TOP = 228.dp
private val CARD_HEIGHT = 195.dp
private val CARD_SPACE = 203.dp
private val CARD_INSET = 16.dp
private val ROW = 48.dp
private val GLIDE = 24.dp
private val ROW_LOGO = DpSize(57.dp, 32.dp)
private val CARD_LOGO = DpSize(96.dp, 54.dp)

/** How far below the top of the screen a row sits that is [away] rows from the selected one. The card takes more room than a row. */
private fun rowTop(away: Float): Dp = CARD_TOP + when {
    away <= 0f -> ROW * away
    away < 1f -> CARD_SPACE * away
    else -> CARD_SPACE + ROW * (away - 1)
}

/** The card is there once the list has come to rest. While it runs, only the rows are. */
private fun cardAlpha(behind: Float): Float = (1f - abs(behind) * 2).coerceIn(0f, 1f)

/** Rows fade towards both ends, and where a card as visible as [card] takes their place. */
private fun rowAlpha(away: Float, card: Float): Float {
    val distance = abs(away)
    val reach = if (away < 0f) REACH_UP else REACH_DOWN
    return ((reach - distance) / (reach - 1)).coerceIn(0f, 1f) * maxOf(distance.coerceAtMost(1f), 1f - card)
}

/** The channels of [browser] over the left of the picture. The selected one stays in place and the others glide past it. */
@Composable
internal fun LiveChannelList(browser: ChannelBrowser, session: LiveSession, imageLoader: ImageLoader?) {
    val tick by rememberMinuteTick()
    val now = tick.toEpochMilli()
    val schedule = remember { mutableStateMapOf<String, List<Programme>>() }
    val list = browser.list
    LaunchedEffect(list, guideStart(now)) {
        val together = list.channels.filter { it.origin.together }
        if (together.isNotEmpty()) schedule.putAll(session.programmes(together, now))
    }
    val tileOf = { channel: LiveChannel ->
        val day = schedule[channel.id]
        LiveTile(channel, day?.firstOrNull { it.isOn(now) }, day?.firstOrNull { it.startMs > now }, channel.id in session.favorites, day == null)
    }
    Box(Modifier.fillMaxSize().listShade()) {
        NextClock(tick, Modifier.align(Alignment.TopEnd).padding(top = 38.dp, end = SAFE_X))
        key(list.title) {
            ChannelWheel(browser, session, tileOf, now, imageLoader) { channel ->
                if (channel.origin.together) return@ChannelWheel
                delay(SETTLE_MS)
                schedule.putAll(session.programmes(listOf(channel), now))
            }
        }
        ListTitles(browser)
    }
}

private fun Modifier.listShade(): Modifier = drawBehind {
    val width = SHADE.toPx()
    drawRect(
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.92f), SHADE_TURN to Color.Black.copy(alpha = 0.72f), 1f to Color.Transparent, startX = 0f, endX = width,
        ),
        size = Size(width, size.height),
    )
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), 0f, 90.dp.toPx()))
}

/** The names of the lists. There can be more than fit, so the row follows the current one and keeps the one before it in sight. */
@Composable
private fun ListTitles(browser: ChannelBrowser) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    val instant = LocalLowEffects.current
    val before = with(LocalDensity.current) { TITLE_BEFORE.roundToPx() }
    val current = browser.lists.indexOfFirst { it.title == browser.list.title }.coerceAtLeast(0)
    val row = rememberLazyListState(initialFirstVisibleItemIndex = current)
    LaunchedEffect(current, instant) {
        if (instant) row.scrollToItem(current, -before) else row.animateScrollToItem(current, -before)
    }
    LazyRow(
        Modifier.padding(top = TITLES_TOP).width(TITLES_WIDTH).titlesFade(),
        state = row,
        contentPadding = PaddingValues(start = SAFE_X, end = TITLES_FADE, bottom = UNDERLINE_ROOM),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        userScrollEnabled = false,
    ) {
        itemsIndexed(browser.lists, key = { _, list -> list.title }) { index, list ->
            BasicText(
                list.title,
                style = NextType.row.copy(color = if (index == current) tokens.screen else tokens.dim),
                maxLines = 1,
                modifier = Modifier.drawBehind { if (index == current) drawRect(accent, Offset(0f, size.height + 3.dp.toPx()), Size(size.width, 2.dp.toPx())) },
            )
        }
    }
}

private fun Modifier.titlesFade(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val start = SAFE_X.toPx() / size.width
    val end = 1f - TITLES_FADE.toPx() / size.width
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, start to Color.Black, end to Color.Black, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}

@Composable
private fun ChannelWheel(
    browser: ChannelBrowser,
    session: LiveSession,
    tileOf: (LiveChannel) -> LiveTile,
    nowMs: Long,
    imageLoader: ImageLoader?,
    fill: suspend (LiveChannel) -> Unit,
) {
    val cursor = browser.cursor
    val instant = LocalLowEffects.current
    val position = remember { Animatable(cursor.toFloat()) }
    LaunchedEffect(cursor, instant) {
        if (instant) position.snapTo(cursor.toFloat()) else position.animateTo(cursor.toFloat(), spring(stiffness = Spring.StiffnessMediumLow))
    }
    val middle by remember { derivedStateOf { position.value.roundToInt() } }
    val size = browser.list.channels.size
    val watching = session.dial.channel

    Spacer(
        Modifier.offset(SAFE_X - CARD_INSET, CARD_TOP).size(WIDTH + CARD_INSET * 2, CARD_HEIGHT)
            .background(LocalNextTokens.current.screen.copy(alpha = PLATE_ALPHA), RoundedCornerShape(12.dp)),
    )
    for (place in middle - minOf(REACH_UP, (size - 1) / 2)..middle + minOf(REACH_DOWN, size / 2)) {
        key(place) {
            val channel = browser.at(place)
            LaunchedEffect(channel.id, guideStart(nowMs)) { fill(channel) }
            ChannelRow(
                tileOf(channel),
                watching = channel.id == watching.id,
                imageLoader,
                Modifier
                    .graphicsLayer {
                        val away = place - position.value
                        translationY = rowTop(away).toPx()
                        alpha = rowAlpha(away, cardAlpha(cursor - position.value))
                    }
                    .then(if (place == cursor) Modifier.clearAndSetSemantics {} else Modifier),
            )
        }
    }
    ChannelCard(
        tileOf(browser.selected),
        problem = session.dial.failure.takeIf { browser.selected.id == watching.id },
        nowMs,
        imageLoader,
        Modifier.graphicsLayer {
            val away = cursor - position.value
            translationY = CARD_TOP.toPx() + (away * GLIDE.toPx()).coerceIn(-GLIDE.toPx(), GLIDE.toPx())
            alpha = cardAlpha(away)
        },
    )
}

@Composable
private fun ChannelRow(tile: LiveTile, watching: Boolean, imageLoader: ImageLoader?, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    Row(
        modifier.padding(start = SAFE_X).width(WIDTH).height(ROW),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(tile.channel, imageLoader, NextType.meta, ROW_LOGO)
        Column(Modifier.weight(1f)) {
            Line(tile.channel.label, NextType.meta.copy(color = tokens.dim))
            Line(tile.now?.heading ?: tile.unknown, NextType.item.copy(color = if (tile.now == null) tokens.dim else tokens.screen))
        }
        if (watching) {
            BasicText("Watching", style = NextType.meta.copy(color = tokens.screen))
            Spacer(Modifier.size(8.dp).background(LocalAccent.current, CircleShape))
        }
    }
}

@Composable
private fun ChannelCard(tile: LiveTile, problem: String?, nowMs: Long, imageLoader: ImageLoader?, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    val clockTime = rememberClockTime()
    val now = tile.now
    Column(
        modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(start = SAFE_X, top = CARD_INSET).width(WIDTH).height(CARD_HEIGHT - CARD_INSET),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(tile.channel, imageLoader, NextType.row, CARD_LOGO)
            Column(Modifier.weight(1f)) {
                Line(tile.channel.label, NextType.action.copy(color = tokens.dim))
                Line(now?.heading ?: tile.unknown, NextType.title.copy(color = tokens.screen))
            }
        }
        if (now != null) ProgrammeProgress(now.progress(nowMs))
        if (now != null) {
            Row(Modifier.padding(top = 4.dp)) {
                Line(now.times(clockTime), NextType.action.copy(color = tokens.screen), Modifier.weight(1f))
                Line("${minutesLeft(now, nowMs)} min left", NextType.action.copy(color = tokens.dim))
            }
        }
        now?.summary?.let {
            BasicText(
                it,
                style = NextType.body.copy(color = tokens.screen), maxLines = ABOUT_LINES, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        val last = problem ?: tile.next?.let { "Next at ${clockTime(it.startMs)}: ${it.heading}" }
        if (last != null) Line(last, NextType.action.copy(color = if (problem == null) tokens.dim else tokens.screen))
    }
}

private val LiveChannel.label: String get() = listOfNotNull(number, title).joinToString("  ")

internal fun minutesLeft(programme: Programme, nowMs: Long): Long = (programme.endMs - nowMs + MINUTE_MS - 1) / MINUTE_MS

@Composable
private fun ChannelLogo(channel: LiveChannel, imageLoader: ImageLoader?, initial: TextStyle, size: DpSize) {
    val tokens = LocalNextTokens.current
    val logo = channel.logo
    Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(tokens.line), contentAlignment = Alignment.Center) {
        if (logo != null && imageLoader != null) {
            LogoTile(logo, size, imageLoader, Modifier.fillMaxSize())
        } else {
            BasicText(channel.title.take(1), style = initial.copy(color = tokens.dim), modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

@Composable
internal fun Line(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    BasicText(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(top = 3.dp))
}

@Composable
internal fun ProgrammeProgress(progress: Float) {
    val track = LocalNextTokens.current.track
    val accent = LocalAccent.current
    Spacer(
        Modifier.padding(top = 14.dp).fillMaxWidth().height(3.dp).drawBehind {
            drawRect(track)
            drawRect(accent, size = Size(size.width * progress, size.height))
        },
    )
}
