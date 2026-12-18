package com.garulf.overwatch.home.band

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.flow.StateFlow

const val LOWER_BAND_TAG = "lower-band"
const val BAND_COUNT_TAG = "band-count"

fun bandRowTag(kind: BandRowKind) = "band-row-${kind.name}"

fun bandCardTag(key: String) = "band-card-$key"

private val ROW_START = 27.dp
private val CARD_GAP = 9.dp
private val HEADING_HEIGHT = 24.dp
private val HEADING_GAP = 3.dp
private val GLOW_ROOM = 6.dp
private val CAPTION_GAP = 7.5.dp
private val CAPTION_TITLE_HEIGHT = 18.dp
private val CAPTION_DETAIL_HEIGHT = 13.5.dp
private val ROW_BOTTOM_GAP = 12.dp
private val CAPTION_HEIGHT = CAPTION_GAP + CAPTION_TITLE_HEIGHT + CAPTION_DETAIL_HEIGHT + ROW_BOTTOM_GAP
private const val CAPTION_FADE_MS = 140
private const val DETAIL_SEPARATOR = " · "

/** One row's height: heading, room for the focus glow, the capsules and the caption under the focused one. */
val BAND_ROW_HEIGHT: Dp = HEADING_HEIGHT + HEADING_GAP + GLOW_ROOM + BAND_CAPSULE_HEIGHT + CAPTION_HEIGHT

fun bandHeight(rows: Int): Dp = BAND_ROW_HEIGHT * rows

val ROW_HEADING_STYLE = TextStyle(
    color = Color.White.copy(alpha = 0.7f),
    fontSize = 16.5.sp,
    lineHeight = 21.sp,
    fontWeight = FontWeight.Bold,
)

/** The card a row should focus again: the remembered one while it exists, else the one now at its index. */
private class RowMemory(var key: String?, var index: Int) {
    fun target(cards: List<BandCard>): String? =
        key?.takeIf { remembered -> cards.any { it.key == remembered } }
            ?: cards.getOrNull(index.coerceAtMost(cards.lastIndex))?.key

    companion object {
        val Saver = listSaver<RowMemory, Any?>(
            save = { listOf(it.key, it.index) },
            restore = { RowMemory(it[0] as String?, it[1] as Int) },
        )
    }
}

internal class RowFocus {
    val row = FocusRequester()
    var rememberedCard: () -> FocusRequester? = { null }

    fun destination(): FocusRequester = rememberedCard() ?: row

    fun requestFocus(): Boolean = rememberedCard()?.requestFocusIfAttached() == true || row.requestFocusIfAttached()
}

/**
 * Where focus goes into, between and out of the band's rows. Each row comes back to the card it
 * last focused; Home uses [requestFocus] to come back to the band after a page opened from it.
 */
class BandFocus {
    internal val rows = HashMap<BandRowKind, RowFocus>()
    internal var order: List<BandRowKind> = emptyList()
    internal var loaded = false
    internal var focusedRow: BandRowKind? = null
    internal var up: FocusRequester = FocusRequester.Default
    internal var below: () -> FocusRequester? = { null }

    /** Down from the shelf: the first row, else whatever sits below the band; nowhere until the band has loaded. */
    fun entry(): FocusRequester? = if (!loaded) null else order.firstOrNull()?.let { destination(it) } ?: below()

    fun requestFocus(): Boolean {
        val kind = focusedRow?.takeIf { it in order } ?: order.firstOrNull() ?: return false
        return rows[kind]?.requestFocus() == true
    }

    /** Up from below the band lands on the last row. */
    fun requestLast(): Boolean = order.lastOrNull()?.let { rows[it]?.requestFocus() } == true

    private fun destination(kind: BandRowKind): FocusRequester? = rows[kind]?.destination()

    internal fun above(kind: BandRowKind): FocusRequester {
        val index = order.indexOf(kind)
        if (index < 0) return FocusRequester.Cancel
        return if (index == 0) up else destination(order[index - 1]) ?: FocusRequester.Cancel
    }

    internal fun belowOf(kind: BandRowKind): FocusRequester {
        val index = order.indexOf(kind)
        if (index < 0) return FocusRequester.Cancel
        return order.getOrNull(index + 1)?.let { destination(it) } ?: below() ?: FocusRequester.Cancel
    }
}

/**
 * Home's rows under the Recent shelf: What's New, Household and Recommended, each a heading over
 * a rail of capsules. A row with nothing in it is not shown. It collects [band] itself, so a band
 * update never recomposes the shelf. [onRowFocused] reports the focused row's position so Home can
 * slide it into view; [isActive] says whether focus belongs to the band, so a removed card or row
 * can hand focus on. The rows run past the bottom of the screen at full height rather than
 * squeezing into what is left of it.
 */
@Composable
fun LowerBand(
    band: StateFlow<HomeBand>,
    imageLoader: ImageLoader,
    focus: BandFocus,
    upFocus: FocusRequester,
    onOpen: (BandCard) -> Unit,
    modifier: Modifier = Modifier,
    isActive: () -> Boolean = { false },
    onRowFocused: (Int) -> Unit = {},
    downFocus: () -> FocusRequester? = { null },
) {
    RecomposeProbe("band")
    val state by band.collectAsStateWithLifecycle()
    val kinds = remember(state.rows) { state.rows.map { it.kind } }
    var focusedName by rememberSaveable { mutableStateOf<String?>(null) }
    val focusedKind = BandRowKind.entries.firstOrNull { it.name == focusedName }
    val currentDownFocus by rememberUpdatedState(downFocus)
    SideEffect {
        focus.order = kinds
        focus.loaded = state.loaded
        focus.focusedRow = focusedKind
        focus.up = upFocus
    }
    DisposableEffect(focus) {
        focus.below = { currentDownFocus() }
        onDispose {
            focus.loaded = false
            focus.order = emptyList()
        }
    }
    FocusedRowReport(kinds, focusedKind, onRowFocused)
    LostRowRecovery(kinds, focusedKind, focus, upFocus, isActive)

    if (!state.loaded) {
        Spacer(modifier.testTag(LOWER_BAND_TAG).fillMaxWidth())
        return
    }
    Column(
        modifier
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .testTag(LOWER_BAND_TAG)
            .fillMaxWidth(),
    ) {
        state.rows.forEach { row ->
            key(row.kind) {
                BandRowView(
                    row = row,
                    count = if (row.kind == BandRowKind.HOUSEHOLD) state.householdCount else 0,
                    imageLoader = imageLoader,
                    focus = focus,
                    onOpen = onOpen,
                    onFocused = { focusedName = row.kind.name },
                    ownsLostFocus = { isActive() && focusedName == row.kind.name },
                )
            }
        }
    }
}

@Composable
private fun FocusedRowReport(kinds: List<BandRowKind>, focused: BandRowKind?, onRowFocused: (Int) -> Unit) {
    val report by rememberUpdatedState(onRowFocused)
    LaunchedEffect(kinds, focused) {
        val index = focused?.let(kinds::indexOf)?.takeIf { it >= 0 } ?: return@LaunchedEffect
        report(index)
    }
}

private class LastRows(var kinds: List<BandRowKind>)

/** When the focused row empties and goes away, focus moves to the row that took its place, else the one above, else the shelf. */
@Composable
private fun LostRowRecovery(
    kinds: List<BandRowKind>,
    focused: BandRowKind?,
    focus: BandFocus,
    upFocus: FocusRequester,
    isActive: () -> Boolean,
) {
    val previous = remember { LastRows(kinds) }
    LaunchedEffect(kinds) {
        val before = previous.kinds
        previous.kinds = kinds
        if (focused == null || focused in kinds || !isActive()) return@LaunchedEffect
        val lostAt = before.indexOf(focused).takeIf { it >= 0 } ?: return@LaunchedEffect
        withFrameNanos {}
        val replacement = kinds.getOrNull(lostAt.coerceAtMost(kinds.lastIndex))
        if (replacement == null || focus.rows[replacement]?.requestFocus() != true) upFocus.requestFocusIfAttached()
    }
}

@Composable
private fun BandRowView(
    row: BandRow,
    count: Int,
    imageLoader: ImageLoader,
    focus: BandFocus,
    onOpen: (BandCard) -> Unit,
    onFocused: () -> Unit,
    ownsLostFocus: () -> Boolean,
) {
    val rowFocus = remember { RowFocus() }
    val memory = rememberSaveable(saver = RowMemory.Saver) { RowMemory(null, 0) }
    val cardRequesters = remember { HashMap<String, FocusRequester>() }
    val currentCards by rememberUpdatedState(row.cards)
    DisposableEffect(focus, row.kind) {
        rowFocus.rememberedCard = { memory.target(currentCards)?.let(cardRequesters::get) }
        focus.rows[row.kind] = rowFocus
        onDispose { focus.rows.remove(row.kind, rowFocus) }
    }
    LaunchedEffect(row.cards) {
        val lost = memory.key != null && row.cards.none { it.key == memory.key }
        if (!lost || !ownsLostFocus()) return@LaunchedEffect
        withFrameNanos {}
        rowFocus.requestFocus()
    }
    val currentOnFocused by rememberUpdatedState(onFocused)
    Column(
        Modifier
            .testTag(bandRowTag(row.kind))
            .fillMaxWidth()
            .onFocusChanged { if (it.hasFocus) currentOnFocused() },
    ) {
        RowHeading(row.kind, count)
        Spacer(Modifier.height(HEADING_GAP))
        LazyRow(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = ROW_START, end = ROW_START, top = GLOW_ROOM),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            modifier = Modifier
                .fillMaxWidth()
                .height(GLOW_ROOM + BAND_CAPSULE_HEIGHT + CAPTION_HEIGHT)
                .focusRequester(rowFocus.row)
                .focusGroup(),
        ) {
            itemsIndexed(row.cards, key = { _, card -> card.key }, contentType = { _, _ -> "band-card" }) { index, card ->
                val requester = remember { FocusRequester() }
                DisposableEffect(card.key) {
                    cardRequesters[card.key] = requester
                    onDispose { cardRequesters.remove(card.key, requester) }
                }
                var focused by remember { mutableStateOf(false) }
                Column(Modifier.width(BAND_CAPSULE_WIDTH)) {
                    BandCapsule(
                        card = card,
                        imageLoader = imageLoader,
                        focused = focused,
                        onClick = { onOpen(card) },
                        modifier = Modifier
                            .focusRequester(requester)
                            .focusProperties {
                                up = focus.above(row.kind)
                                down = focus.belowOf(row.kind)
                                if (index == 0) left = FocusRequester.Cancel
                                if (index == row.cards.lastIndex) right = FocusRequester.Cancel
                            }
                            .onFocusChanged {
                                focused = it.isFocused
                                if (it.isFocused) {
                                    memory.key = card.key
                                    memory.index = index
                                }
                            },
                    )
                    CardCaption(card, visible = focused)
                }
            }
        }
    }
}

@Composable
private fun RowHeading(kind: BandRowKind, count: Int) {
    Row(
        modifier = Modifier.padding(start = ROW_START).height(HEADING_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.5.dp),
    ) {
        Text(kind.heading, style = ROW_HEADING_STYLE)
        if (count > 0) CountBadge(count)
    }
}

@Composable
private fun CountBadge(count: Int) {
    Text(
        text = count.toString(),
        color = Color.White,
        fontSize = 10.5.sp,
        lineHeight = 13.5.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .testTag(BAND_COUNT_TAG)
            .background(LocalAccent.current, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** The focused card's title, then its category and details, under the capsule like the Recent shelf's now line. */
@Composable
private fun CardCaption(card: BandCard, visible: Boolean) {
    val duration = if (LocalLowEffects.current) 0 else CAPTION_FADE_MS
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))) {
        Column(Modifier.fillMaxWidth().padding(top = CAPTION_GAP)) {
            Text(
                text = card.title,
                color = OverwatchColors.Text,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(CAPTION_TITLE_HEIGHT),
            )
            CaptionDetail(card)
        }
    }
}

@Composable
private fun CaptionDetail(card: BandCard) {
    val details = listOf(card.dateLabel, card.subtitle).filter { it.isNotBlank() }.distinct().joinToString(DETAIL_SEPARATOR)
    Row(Modifier.height(CAPTION_DETAIL_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        if (card.category.isNotEmpty()) {
            Text(
                text = card.category + if (details.isEmpty()) "" else DETAIL_SEPARATOR,
                color = categoryColor(card.category),
                style = detailStyle,
                maxLines = 1,
            )
        }
        Text(
            text = details,
            color = Color.White.copy(alpha = 0.5f),
            style = detailStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val detailStyle = TextStyle(
    fontSize = 9.sp,
    lineHeight = 10.5.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.375.sp,
)
