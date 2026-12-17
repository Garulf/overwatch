package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun CollectionGrid(
    collections: List<PlexCollection>,
    imageLoader: ImageLoader,
    up: FocusRequester,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onSelect: (PlexCollection) -> Unit,
    restoreKey: String?,
    modifier: Modifier = Modifier,
) {
    val tabFocus = up
    var pending by remember(restoreKey) { mutableStateOf(restoreKey) }
    val target = remember(collections, pending) { if (pending == null) -1 else collections.indexOfFirst { it.key == pending } }
    val restore = remember { FocusRequester() }
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = target.coerceAtLeast(0))
    LaunchedEffect(target, pending, overlayOpen) {
        if (target < 0 || overlayOpen) return@LaunchedEffect
        withFrameNanos {}
        if (state.layoutInfo.visibleItemsInfo.none { it.key == pending }) state.scrollToItem(target)
        repeat(20) {
            withFrameNanos {}
            if (restore.requestFocusIfAttached()) {
                pending = null
                return@LaunchedEffect
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, LIBRARY_CAPSULE_WIDTH) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = state,
            modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
            contentPadding = PaddingValues(
                start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM,
            ),
            horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
            verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
        ) {
            itemsIndexed(collections, key = { _, collection -> collection.key }) { index, collection ->
                val openMenu = {
                    pending = collection.key
                    onOpenMenu()
                }
                CollectionCard(
                    collection, imageLoader,
                    modifier = Modifier
                        .testTag("collection-${collection.key}")
                        .then(if (index == target) Modifier.focusRequester(restore) else Modifier)
                        .focusProperties {
                            canFocus = !overlayOpen
                            if (index < grid.columns) this.up = tabFocus
                        }
                        .onPreviewKeyEvent { consumeLeft(it, openMenu.takeIf { !overlayOpen && isFirstColumn(index, grid.columns) }) }
                        .footerHints(FooterHint.ok("Open")),
                    onClick = { if (!overlayOpen) onSelect(collection) },
                )
            }
        }
    }
}

@Composable
private fun CollectionCard(collection: PlexCollection, imageLoader: ImageLoader, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val art = remember(collection.poster) { collection.poster?.let { PlexArt(it, PlexArtSizes.POSTER) } }
    var missing by remember(art) { mutableStateOf(art == null) }
    val accent = LocalAccent.current
    val glow = rememberArtGlow(art, imageLoader, accent, focused && !LocalLowEffects.current)
    Column(
        modifier.onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Spacer(Modifier.fillMaxWidth(0.83f).offset(y = (-6).dp).height(3.dp).background(OverwatchColors.Card))
            Spacer(Modifier.fillMaxWidth(0.92f).offset(y = (-3).dp).height(3.dp).background(OverwatchColors.Pill))
            Box(
                Modifier.fillMaxWidth().height(LIBRARY_CAPSULE_WIDTH * POSTER_ASPECT)
                    .capsuleFocus(focused, glow).background(OverwatchColors.Card),
                contentAlignment = Alignment.Center,
            ) {
                if (missing) {
                    val tint = remember(accent) { Brush.linearGradient(listOf(accent.copy(alpha = 0.38f), OverwatchColors.Band)) }
                    Spacer(Modifier.fillMaxSize().background(tint))
                    Text(
                        initialsOf(collection.title), color = OverwatchColors.Text, fontWeight = FontWeight.ExtraBold,
                        fontSize = 32.sp, modifier = Modifier.clearAndSetSemantics {},
                    )
                } else {
                    AsyncImage(
                        model = art, imageLoader = imageLoader, contentDescription = null, contentScale = ContentScale.Crop,
                        onError = { missing = true }, modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Text(
            collection.title, color = if (focused) OverwatchColors.Text else OverwatchColors.Soft,
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 11.dp),
        )
        Text(
            collection.section, color = OverwatchColors.Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
