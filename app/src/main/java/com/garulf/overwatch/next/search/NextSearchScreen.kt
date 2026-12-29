package com.garulf.overwatch.next.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.home.AppArt
import com.garulf.overwatch.next.home.GameEntryArt
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextRows
import com.garulf.overwatch.next.ui.NextRowsFocus
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.search.EMPTY_SEARCH_TEXT
import com.garulf.overwatch.search.EMPTY_SEARCH_TITLE
import com.garulf.overwatch.search.NO_RESULTS
import com.garulf.overwatch.search.NO_RESULTS_TEXT
import com.garulf.overwatch.search.SearchPosition
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.SearchTab
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.search.key
import com.garulf.overwatch.search.title
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb

private const val FOCUS_ATTEMPTS = 3
private val FIELD_Y = 34.dp
private val ROWS_Y = 100.dp

@Composable
internal fun NextSearchScreen(viewModel: SearchViewModel, imageLoader: ImageLoader, sceneLoader: NextSceneLoader) {
    NextScreen { NextSearchContent(viewModel, imageLoader, sceneLoader) }
}

@Composable
private fun NextSearchContent(viewModel: SearchViewModel, imageLoader: ImageLoader, sceneLoader: NextSceneLoader) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val now by rememberMinuteTick()
    val latestRows = remember(results) { foundRows(results) }
    var rows by remember { mutableStateOf(latestRows) }
    val rowsFocus = remember(query) { NextRowsFocus() }
    val fieldFocus = remember { FocusRequester() }
    var inRows by remember { mutableStateOf(false) }
    var rowsRequests by remember { mutableIntStateOf(0) }

    fun rowsDestination() = rowsFocus.destination(rows.getOrNull(rowsFocus.rowIndex(rows)))

    LaunchedEffect(viewModel) {
        val opened = viewModel.returnTo?.key
        val row = rows.firstOrNull { row -> row.entries.any { it.key == opened } }
        if (opened == null || row == null) {
            withFrameNanos {}
            fieldFocus.requestFocusIfAttached()
            return@LaunchedEffect
        }
        rowsFocus.moveTo(row.key)
        rowsFocus.startAt(row, opened)
        rowsRequests++
    }

    LaunchedEffect(latestRows) {
        val moved = if (inRows) rowsFocus.replacementRow(rows, latestRows) else null
        if (moved != null) {
            rowsFocus.moveTo(moved)
            rowsRequests++
        } else if (inRows && latestRows.isEmpty()) {
            inRows = false
            fieldFocus.requestFocusIfAttached()
        }
        rows = latestRows
    }

    LaunchedEffect(rowsRequests) {
        if (rowsRequests == 0) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (rowsDestination()?.requestFocusIfAttached() == true) return@LaunchedEffect
        }
        fieldFocus.requestFocusIfAttached()
    }

    val open = { result: SearchResult ->
        if (result is SearchResult.Media || result is SearchResult.Game) {
            viewModel.returnTo = SearchPosition(SearchTab.ALL, result.key, firstVisibleIndex = 0, scrollOffset = 0)
        }
        when (result) {
            is SearchResult.App -> viewModel.launch(result.app)
            is SearchResult.Media -> viewModel.open(result)
            is SearchResult.Game -> viewModel.open(result)
            is SearchResult.Video -> viewModel.play(result)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LitStage(
            art = { foundArt(rowsFocus.entry(rows)?.result.takeIf { inRows }, hostId.orEmpty()) },
            hero = false,
            loader = sceneLoader,
            lowEffects = LocalLowEffects.current,
        )
        if (rows.isEmpty()) {
            if (query.isBlank()) EmptySearch(EMPTY_SEARCH_TITLE, EMPTY_SEARCH_TEXT) else EmptySearch(NO_RESULTS, NO_RESULTS_TEXT)
        } else {
            NextRows(
                rows = rows,
                focus = rowsFocus,
                restingY = null,
                focusedY = ROWS_Y,
                up = { fieldFocus },
                modifier = Modifier.onFocusChanged { inRows = it.hasFocus },
            ) { entry, shape, focused, cardModifier ->
                FoundCard(entry.result, shape, focused, imageLoader, cardModifier) { open(entry.result) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = SAFE_X, end = SAFE_X, top = FIELD_Y).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NextSearchField(
                query = query,
                onQueryChange = viewModel::setQuery,
                onEnterResults = { rowsDestination()?.requestFocusIfAttached() },
                modifier = Modifier.focusRequester(fieldFocus),
            )
            if (query.isNotEmpty()) {
                ClearSearchButton(
                    onClick = {
                        fieldFocus.requestFocusIfAttached()
                        viewModel.setQuery("")
                    },
                    modifier = Modifier.focusProperties {
                        left = fieldFocus
                        right = FocusRequester.Cancel
                        down = rowsDestination() ?: FocusRequester.Cancel
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            NextClock(now)
        }
        MessageBar(message, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun EmptySearch(title: String, text: String) {
    val tokens = LocalNextTokens.current
    Column(Modifier.fillMaxWidth().padding(horizontal = SAFE_X), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(238.dp))
        BasicText(title, style = NextType.title.copy(color = tokens.screen, textAlign = TextAlign.Center))
        BasicText(text, style = NextType.item.copy(color = tokens.dim, textAlign = TextAlign.Center), modifier = Modifier.padding(top = 9.dp))
    }
}

@Composable
private fun FoundCard(
    result: SearchResult,
    shape: NextShape,
    focused: Boolean,
    imageLoader: ImageLoader,
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    val tile = when (result) {
        is SearchResult.App -> TileItem(result.app)
        is SearchResult.Game -> TileItem(result.entry)
        is SearchResult.Media, is SearchResult.Video -> null
    }
    NextCard(
        shape = shape,
        title = result.title,
        subtitle = result.subtitle,
        focused = focused,
        progress = (result as? SearchResult.Media)?.let { progressOf(it.item) } ?: 0f,
        modifier = modifier.tileClick(tile, onOpen),
    ) {
        when (result) {
            is SearchResult.App -> AppArt(result.app, imageLoader)
            is SearchResult.Game -> GameEntryArt(result.entry, imageLoader)
            is SearchResult.Video -> CardPicture(YouTubeThumb(result.video.videoId, ThumbKind.WIDE), result.title, imageLoader)
            is SearchResult.Media -> CardPicture(foundPicture(result.item.displayItem(), shape), result.title, imageLoader)
        }
    }
}

private fun foundPicture(item: PlexItem, shape: NextShape): PlexArt? =
    if (shape == NextShape.POSTER) posterPath(item)?.let { PlexArt(it, PlexArtSizes.POSTER) }
    else (episodePath(item) ?: widePath(item))?.let { PlexArt(it, PlexArtSizes.WIDE) }
