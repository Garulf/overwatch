package com.garulf.overwatch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.garulf.overwatch.ui.split.ChevronGlyph
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val SECTION_TOP_GAP = 18.dp
val SECTION_HEADER_GAP = 7.5.dp
val SECTION_LANDING = 30.dp
val SECTION_ROW_GAP = 12.dp
private val SECTION_LAST_PADDING = 30.dp
private val RULE_START_GAP = 6.dp
private val RULE_TOP = 6.dp
private val RULE_HEIGHT = 0.75.dp
private val ROW_VERTICAL_PADDING = 12.dp
private const val SCROLL_MS = 250
private const val FOCUS_ATTEMPTS = 20
private val HeaderRule = Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.03f), Color.White.copy(alpha = 0.15f)))

fun pageSectionTag(key: String) = "page-section-$key"
fun pageTileTag(sectionKey: String, itemKey: String) = "page-tile-$sectionKey-$itemKey"
const val PAGE_TOP_TAG = "page-top"
const val PAGE_MORE_TAG = "page-more"

/** One headed section under a page's first screen. */
sealed interface PageSection {
    val key: String
    val title: String
}

/** A section with nothing to focus, such as a show's About block; it is revealed with the row under it, or focused when no row follows. */
class PageBlock(override val key: String, override val title: String, val content: @Composable () -> Unit) : PageSection

/** A focusable row of tiles that remembers its last tile, also across a page opened from it. */
class PageRow<T>(
    override val key: String,
    override val title: String,
    val items: List<T>,
    val itemKey: (T) -> String,
    val tile: @Composable (item: T, modifier: Modifier, onClick: () -> Unit) -> Unit,
    val onOpen: ((T) -> Unit)? = null,
    val gap: Dp = SECTION_ROW_GAP,
) : PageSection

/** Steam's section header: the title, then a faint rule that brightens towards the right edge. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = PAGE_EDGE), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            color = Color.White,
            fontSize = 13.5.sp,
            lineHeight = 16.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier
                .padding(start = RULE_START_GAP, top = RULE_TOP)
                .weight(1f)
                .height(RULE_HEIGHT)
                .background(HeaderRule),
        )
    }
}

@Composable
private fun MoreSections(sections: List<PageSection>) {
    val titles = sections.map { it.title }.distinct()
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = PAGE_EDGE)
            .testTag(PAGE_MORE_TAG)
            .clearAndSetSemantics { contentDescription = "Scroll down for ${titles.joinToString()}" },
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(RULE_HEIGHT).background(HeaderRule))
        ChevronGlyph(OverwatchColors.AccentLight, Modifier.size(15.dp))
        Text(
            titles.joinToString("   ·   "),
            color = OverwatchColors.Soft,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 620.dp),
        )
        Box(Modifier.weight(1f).height(RULE_HEIGHT).background(HeaderRule))
    }
}

/** Where focus goes back to when a page reopens after a tile opened another page. */
@Stable
class PageRestore internal constructor(initial: String?) {
    internal var target by mutableStateOf(initial)
    internal val focus = FocusRequester()

    /** True while a tile is waiting to take focus back; the page must not focus Play meanwhile. */
    val pending: Boolean get() = target != null

    internal fun remember(sectionKey: String, itemKey: String) {
        target = sectionKey + SEPARATOR + itemKey
    }

    internal fun matches(sectionKey: String, itemKey: String) = target == sectionKey + SEPARATOR + itemKey

    internal val sectionKey: String? get() = target?.substringBefore(SEPARATOR)

    private companion object {
        const val SEPARATOR = '\u0001'
    }
}

@Composable
fun rememberPageRestore(): PageRestore {
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    val restore = remember { PageRestore(saved) }
    LaunchedEffect(restore) { snapshotFlow { restore.target }.collect { saved = it } }
    return restore
}

@OptIn(ExperimentalFoundationApi::class)
private object NoBringIntoView : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * A page that scrolls like Steam's game page: the first screen ([top], with a flexible hero),
 * then [sections]. Focus moving into a section lands its header [SECTION_LANDING] from the top; focus
 * back in the first screen scrolls to the top. Back from a section returns to Play.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PageBody(
    sections: List<PageSection>,
    playFocus: FocusRequester,
    restore: PageRestore,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    firstRowUp: FocusRequester? = playFocus,
    backEnabled: Boolean = true,
    top: @Composable ColumnScope.(heroModifier: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lowEffects = LocalLowEffects.current
    val landing = with(LocalDensity.current) { (SECTION_LANDING - SECTION_TOP_GAP).roundToPx() }
    val scroller = remember(listState, scope) { PageScroller(listState, scope) }
    var focusedSection by remember { mutableStateOf<String?>(null) }
    val rowSpec = LocalBringIntoViewSpec.current

    BackHandler(enabled = backEnabled && focusedSection != null) {
        scope.launch {
            listState.scrollToItem(0)
            repeat(FOCUS_ATTEMPTS) {
                withFrameNanos {}
                if (playFocus.requestFocusIfAttached()) return@launch
            }
        }
    }
    PageRestoreEffect(sections, restore, listState, landing, playFocus)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewport = maxHeight
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoView) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item(key = PAGE_TOP_TAG, contentType = PAGE_TOP_TAG) {
                    Column(
                        Modifier
                            .testTag(PAGE_TOP_TAG)
                            .fillMaxWidth()
                            .height(viewport)
                            .onFocusChanged {
                                if (it.hasFocus) {
                                    focusedSection = null
                                    scroller.toTop(animate = !lowEffects)
                                }
                            },
                    ) {
                        Column(Modifier.weight(1f)) {
                            CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                                top(Modifier.weight(1f, fill = false).height(viewport * HERO_FRACTION))
                            }
                        }
                        if (sections.isNotEmpty()) MoreSections(sections)
                    }
                }
                itemsIndexed(sections, key = { _, section -> section.key }, contentType = { _, section -> section::class }) { index, section ->
                    val anchor = 1 + anchorOf(sections, index)
                    val last = index == sections.lastIndex
                    Column(
                        Modifier
                            .testTag(pageSectionTag(section.key))
                            .fillMaxWidth()
                            .then(if (last) Modifier.heightIn(min = viewport - SECTION_LANDING + SECTION_TOP_GAP) else Modifier)
                            .padding(top = SECTION_TOP_GAP, bottom = if (last) SECTION_LAST_PADDING else 0.dp)
                            .onFocusChanged {
                                if (it.hasFocus) {
                                    focusedSection = section.key
                                    scroller.toSection(anchor, landing, animate = !lowEffects)
                                } else if (focusedSection == section.key) {
                                    focusedSection = null
                                }
                            },
                    ) {
                        RecomposeProbe("section:${section.key}")
                        SectionHeader(section.title)
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            when (section) {
                                is PageBlock -> Box(
                                    Modifier
                                        .padding(top = SECTION_HEADER_GAP)
                                        .then(if (rowFollows(sections, index)) Modifier else Modifier.focusable()),
                                ) { section.content() }
                                is PageRow<*> -> SectionRow(
                                    section,
                                    restore,
                                    upTarget = firstRowUp.takeIf { index == firstRowIndex(sections) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun anchorOf(sections: List<PageSection>, index: Int): Int {
    var anchor = index
    while (anchor > 0 && sections[anchor - 1] is PageBlock) anchor--
    return anchor
}

private fun rowFollows(sections: List<PageSection>, index: Int) = sections.drop(index + 1).any { it is PageRow<*> }

private fun firstRowIndex(sections: List<PageSection>) = sections.indexOfFirst { it is PageRow<*> }

@Composable
internal fun <T> SectionRow(section: PageRow<T>, restore: PageRestore, upTarget: FocusRequester?) {
    val rowState = rememberLazyListState()
    var lastKey by rememberSaveable { mutableStateOf<String?>(null) }
    val lastFocus = remember { FocusRequester() }
    val restoreIndex = section.items.indexOfFirst { restore.matches(section.key, section.itemKey(it)) }
    LaunchedEffect(restoreIndex) { if (restoreIndex >= 0) rowState.scrollToItem(restoreIndex) }
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (upTarget != null) Modifier.onPreviewKeyEvent { it.isUpPress() && upTarget.requestFocusIfAttached() } else Modifier)
            .focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter) lastFocus.requestFocusIfAttached() } }
            .focusGroup(),
        contentPadding = PaddingValues(horizontal = PAGE_EDGE, vertical = ROW_VERTICAL_PADDING),
        horizontalArrangement = Arrangement.spacedBy(section.gap),
    ) {
        itemsIndexed(section.items, key = { _, item -> section.itemKey(item) }) { index, item ->
            val itemKey = section.itemKey(item)
            val tileModifier = Modifier
                .testTag(pageTileTag(section.key, itemKey))
                .pageMenuEdge(index == 0)
                .then(if (index == restoreIndex) Modifier.focusRequester(restore.focus) else Modifier)
                .then(if (itemKey == lastKey) Modifier.focusRequester(lastFocus) else Modifier)
                .onFocusChanged { if (it.isFocused) lastKey = itemKey }
            section.tile(item, tileModifier) {
                section.onOpen?.let { open ->
                    restore.remember(section.key, itemKey)
                    open(item)
                }
            }
        }
    }
}

@Composable
private fun PageRestoreEffect(
    sections: List<PageSection>,
    restore: PageRestore,
    listState: LazyListState,
    landing: Int,
    playFocus: FocusRequester,
) {
    val target = restore.target
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        val index = sections.indexOfFirst { it.key == restore.sectionKey }
        val section = sections.getOrNull(index) as? PageRow<*>
        val present = section != null && section.items.any { item -> restore.matches(section.key, section.keyOf(item)) }
        if (!present) {
            restore.target = null
            playFocus.requestFocusIfAttached()
            return@LaunchedEffect
        }
        listState.scrollToItem(1 + anchorOf(sections, index), -landing)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (restore.focus.requestFocusIfAttached()) {
                restore.target = null
                return@LaunchedEffect
            }
        }
        restore.target = null
        playFocus.requestFocusIfAttached()
    }
}

private fun KeyEvent.isUpPress() = type == KeyEventType.KeyDown && key == Key.DirectionUp

@Suppress("UNCHECKED_CAST")
private fun <T> PageRow<T>.keyOf(item: Any?): String = itemKey(item as T)

private class PageScroller(private val list: LazyListState, private val scope: CoroutineScope) {
    private var moved = false

    fun toTop(animate: Boolean) = scrollTo(0, 0, animate)

    fun toSection(index: Int, landing: Int, animate: Boolean) = scrollTo(index, landing, animate)

    private fun scrollTo(index: Int, landing: Int, animate: Boolean) {
        scope.launch {
            val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            if (visible != null && visible.offset == landing) return@launch
            val first = !moved
            moved = true
            when {
                first || !animate -> list.scrollToItem(index, -landing)
                visible != null -> list.animateScrollBy((visible.offset - landing).toFloat(), tween(SCROLL_MS, easing = FastOutSlowInEasing))
                else -> list.animateScrollToItem(index, -landing)
            }
        }
    }
}
