package com.garulf.overwatch.home.band

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.TAB_PILL_GAP
import com.garulf.overwatch.ui.TAB_PILL_HEIGHT
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import kotlinx.coroutines.flow.StateFlow

const val LOWER_BAND_TAG = "lower-band"

fun bandPillTag(tab: BandTab) = "band-pill-${tab.name}"

private val PillHint = FooterHint.ok("Select")

fun bandCardTag(key: String) = "band-card-$key"

private val CARDS_TOP_GAP = 18.dp

/** The band's height: pills, the gap, then the card row. */
val BAND_HEIGHT = TAB_PILL_HEIGHT + CARDS_TOP_GAP + BAND_CARD_HEIGHT
private val ROW_START = 27.dp
private val CARD_GAP = 9.dp

internal fun emptyLine(tab: BandTab): String = when (tab) {
    BandTab.WHATS_NEW -> "Nothing new this week."
    BandTab.HOUSEHOLD -> "Checking..."
    BandTab.RECOMMENDED -> "Nothing to suggest yet."
}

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

/**
 * Where focus lands when it enters the card row: the remembered card while it is composed, else the
 * row's first visible card. Home uses it to come back to a card after a page opened from the band.
 */
class BandCardFocus {
    internal val row = FocusRequester()
    internal var rememberedCard: () -> FocusRequester? = { null }

    internal fun destination(): FocusRequester = rememberedCard() ?: row

    fun requestFocus(): Boolean = rememberedCard()?.requestFocusIfAttached() == true || row.requestFocusIfAttached()
}

/**
 * Home's lower band: centred tab pills over a row of cards. It collects [band] itself, so a band
 * update never recomposes the shelf. [pillFocus] lands on the selected pill; [isActive] says whether
 * focus belongs to the band, so a removed card can hand focus on.
 */
@Composable
fun LowerBand(
    band: StateFlow<HomeBand>,
    imageLoader: ImageLoader,
    pillFocus: FocusRequester,
    cardFocus: BandCardFocus,
    upFocus: FocusRequester,
    onOpen: (BandCard) -> Unit,
    modifier: Modifier = Modifier,
    isActive: () -> Boolean = { false },
    downFocus: () -> FocusRequester? = { null },
) {
    RecomposeProbe("band")
    val state by band.collectAsStateWithLifecycle()
    var selectedName by rememberSaveable { mutableStateOf(BandTab.WHATS_NEW.name) }
    val selected = state.tabs.firstOrNull { it.name == selectedName } ?: BandTab.WHATS_NEW
    val cards = state.cards[selected].orEmpty()
    if (!state.loaded) {
        Spacer(modifier.testTag(LOWER_BAND_TAG).fillMaxWidth().height(BAND_HEIGHT))
        return
    }
    val pillsFocused = remember { mutableStateOf(false) }
    val currentDownFocus by rememberUpdatedState(downFocus)
    val below = remember { { currentDownFocus() ?: FocusRequester.Cancel } }
    val pillFocusSet = remember(pillFocus, upFocus, cardFocus) { PillFocus(pillFocus, upFocus, cardFocus, below) }
    val cardFocusSet = remember(cardFocus, pillFocus) { CardFocus(cardFocus, pillFocus, below) }

    Column(modifier.testTag(LOWER_BAND_TAG).fillMaxWidth()) {
        PillRow(
            tabs = state.tabs,
            selected = selected,
            householdCount = state.householdCount,
            hasCards = cards.isNotEmpty(),
            onSelect = { selectedName = it.name },
            focus = pillFocusSet,
            focused = pillsFocused,
        )
        Spacer(Modifier.height(CARDS_TOP_GAP))
        key(selected) {
            TabCards(
                tab = selected,
                cards = cards,
                imageLoader = imageLoader,
                focus = cardFocusSet,
                onOpen = onOpen,
                ownsLostFocus = { isActive() && !pillsFocused.value },
            )
        }
    }
}

private class PillFocus(val selected: FocusRequester, val up: FocusRequester, val cards: BandCardFocus, val below: () -> FocusRequester)

private class CardFocus(val cards: BandCardFocus, val pill: FocusRequester, val below: () -> FocusRequester)

@Composable
private fun PillRow(
    tabs: List<BandTab>,
    selected: BandTab,
    householdCount: Int,
    hasCards: Boolean,
    onSelect: (BandTab) -> Unit,
    focus: PillFocus,
    focused: MutableState<Boolean>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused.value = it.hasFocus }
            .footerHints(PillHint)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(TAB_PILL_GAP, Alignment.CenterHorizontally),
    ) {
        tabs.forEachIndexed { index, tab ->
            TabPill(
                label = tab.label,
                selected = tab == selected,
                onFocused = { onSelect(tab) },
                count = if (tab == BandTab.HOUSEHOLD) householdCount else 0,
                modifier = Modifier
                    .testTag(bandPillTag(tab))
                    .then(if (tab == selected) Modifier.focusRequester(focus.selected) else Modifier)
                    .focusProperties {
                        up = focus.up
                        down = if (hasCards) focus.cards.destination() else focus.below()
                        if (index == 0) left = FocusRequester.Cancel
                        if (index == tabs.lastIndex) right = FocusRequester.Cancel
                    },
            )
        }
    }
}

@Composable
private fun TabCards(
    tab: BandTab,
    cards: List<BandCard>,
    imageLoader: ImageLoader,
    focus: CardFocus,
    onOpen: (BandCard) -> Unit,
    ownsLostFocus: () -> Boolean,
) {
    val memory = rememberSaveable(saver = RowMemory.Saver) { RowMemory(null, 0) }

    LaunchedEffect(cards) {
        val lost = memory.key != null && cards.none { it.key == memory.key }
        if (!lost || !ownsLostFocus()) return@LaunchedEffect
        withFrameNanos {}
        if (cards.isEmpty()) focus.pill.requestFocusIfAttached() else focus.cards.requestFocus()
    }

    if (cards.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(BAND_CARD_HEIGHT)) {
            Text(
                text = emptyLine(tab),
                color = OverwatchColors.MenuIcon,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = ROW_START),
            )
        }
        return
    }
    CardRow(cards, imageLoader, focus, memory, onOpen)
}

@Composable
private fun CardRow(
    cards: List<BandCard>,
    imageLoader: ImageLoader,
    focus: CardFocus,
    memory: RowMemory,
    onOpen: (BandCard) -> Unit,
) {
    val cardRequesters = remember { HashMap<String, FocusRequester>() }
    val currentCards by rememberUpdatedState(cards)
    DisposableEffect(focus.cards) {
        val remembered = { memory.target(currentCards)?.let(cardRequesters::get) }
        focus.cards.rememberedCard = remembered
        onDispose { if (focus.cards.rememberedCard === remembered) focus.cards.rememberedCard = { null } }
    }
    LazyRow(
        state = rememberLazyListState(),
        contentPadding = PaddingValues(horizontal = ROW_START),
        horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        modifier = Modifier
            .fillMaxWidth()
            .height(BAND_CARD_HEIGHT)
            .focusRequester(focus.cards.row)
            .focusGroup(),
    ) {
        itemsIndexed(cards, key = { _, card -> card.key }, contentType = { _, _ -> "band-card" }) { index, card ->
            val requester = remember { FocusRequester() }
            DisposableEffect(card.key) {
                cardRequesters[card.key] = requester
                onDispose { cardRequesters.remove(card.key, requester) }
            }
            BandCardView(
                card = card,
                imageLoader = imageLoader,
                onClick = { onOpen(card) },
                onFocused = {
                    memory.key = card.key
                    memory.index = index
                },
                modifier = Modifier
                    .focusRequester(requester)
                    .focusProperties {
                        up = focus.pill
                        down = focus.below()
                        if (index == 0) left = FocusRequester.Cancel
                        if (index == cards.lastIndex) right = FocusRequester.Cancel
                    },
            )
        }
    }
}
