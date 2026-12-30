package com.garulf.overwatch.next.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.CARD_GAP
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.ROW_HEADING_HEIGHT

internal const val FEATURED_TAG = "next-featured"
private val FOCUS_PADDING = 12.dp

/** One focus target lets the highlight follow the slideshow without moving Android focus. */
@Composable
internal fun FeaturedRow(
    slides: List<HeroSlide>,
    index: Int,
    imageLoader: ImageLoader,
    onSelect: (HeroSlide) -> Unit,
    onLeave: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = index)
    LaunchedEffect(index, slides.size) {
        val layout = list.layoutInfo
        val visible = layout.visibleItemsInfo.any {
            it.index == index && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset - layout.afterContentPadding
        }
        if (!visible) list.scrollToItem(index)
    }
    BasicText(
        "Featured",
        style = NextType.row.copy(color = LocalNextTokens.current.screen),
        maxLines = 1,
        modifier = Modifier.padding(horizontal = SAFE_X).height(ROW_HEADING_HEIGHT - FOCUS_PADDING),
    )
    LazyRow(
        state = list,
        contentPadding = PaddingValues(horizontal = SAFE_X, vertical = FOCUS_PADDING),
        horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        userScrollEnabled = false,
        modifier = modifier
            .fillMaxWidth()
            .height(NextShape.THUMBNAIL.height + FOCUS_PADDING * 2)
            .testTag(FEATURED_TAG)
            .semantics { contentDescription = "${slides[index].title}, ${index + 1} of ${slides.size}" }
            .onFocusChanged {
                focused = it.isFocused
                if (!focused) onLeave()
            }
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) onSelect(slides[(index + step).coerceIn(slides.indices)])
                true
            }
            .clickable(interactionSource = null, indication = null, onClick = onOpen),
    ) {
        itemsIndexed(slides, key = { _, slide -> slide.key }) { position, slide ->
            NextEntryCard(
                entry = slide.entry,
                shape = NextShape.THUMBNAIL,
                focused = focused && position == index,
                actions = null,
                imageLoader = imageLoader,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}
