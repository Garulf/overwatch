package com.garulf.overwatch.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import com.garulf.overwatch.plex.displayItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.CustomArtwork
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.home.BannerArt
import com.garulf.overwatch.home.BannerArtStyle
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.searchIcon
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.icon
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.LibraryPrompt
import com.garulf.overwatch.ui.LibraryGridFocus
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.SearchTile
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.capsuleDecor
import com.garulf.overwatch.ui.capsuleScale
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.rememberCapsuleFocus
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.ui.VideoThumb

const val NO_RESULTS = "No results"
internal const val NO_RESULTS_TEXT = "Check the spelling or try a shorter search."
internal const val EMPTY_SEARCH_TITLE = "Search your library"
internal const val EMPTY_SEARCH_TEXT = "Press OK to enter a title or part of a name."
internal const val SEARCH_PLACEHOLDER = "Search apps, Plex, games and videos"
const val SEARCH_TAB_TAG_PREFIX = "search-tab-"

fun searchTabTag(tab: SearchTab) = "$SEARCH_TAB_TAG_PREFIX${tab.name}"

fun searchResultTag(result: SearchResult) = "search-result-${result.key}"

private const val SEARCH_COLUMNS = 6
private const val HEADER_ASPECT = 460f / 215f
private val SEARCH_EDGE = 27.dp
private val FIELD_HEIGHT = 38.dp
private val FIELD_ICON = 13.5.dp
private val FIELD_ICON_INSET = 10.dp
private val GRID_GAP = 9.dp
private val TILE_HEIGHT = 96.dp
private val TILE_ART_MARGIN = 4.5.dp
private val TYPE_ROW_HEIGHT = 16.5.dp
private val TYPE_ICON = 12.dp
private val TYPE_ICON_GAP = 5.dp
private val TILE_ART_STYLE = BannerArtStyle(iconSize = 28.dp, labelSize = 10.sp, padding = 8.dp, gap = 6.dp)

private data class SearchPage(val tab: SearchTab, val results: List<SearchResult>)

@Composable
fun SearchScreen(viewModel: SearchViewModel, imageLoader: ImageLoader) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val fieldFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val tileFocus = remember { FocusRequester() }
    var restore by remember(viewModel) { mutableStateOf(viewModel.returnTo) }
    var chosenTab by remember(viewModel) { mutableStateOf(restore?.tab ?: SearchTab.ALL) }
    val tabs = remember(results) { visibleTabs(results) }
    val tab = shownTab(chosenTab, tabs)
    val gridFocus = remember(tab) { LibraryGridFocus() }

    LaunchedEffect(viewModel) {
        if (restore == null || results.isEmpty()) {
            restore = null
            withFrameNanos {}
            fieldFocus.requestFocusIfAttached()
        }
    }

    Box(Modifier.fillMaxSize().libraryBackground().padding(bottom = FOOTER_HEIGHT)) {
        Column(Modifier.fillMaxSize()) {
            SearchField(
                query = query,
                onQueryChange = viewModel::setQuery,
                onSubmit = { gridFocus.entry.requestFocusIfAttached() },
                onDown = { pillFocus.requestFocusIfAttached() || gridFocus.entry.requestFocusIfAttached() },
                modifier = Modifier.focusRequester(fieldFocus),
            )
            if (tabs.isNotEmpty()) {
                LibraryTabs(
                    tabs = tabs.keys.toList(),
                    selected = tab,
                    label = { it.label },
                    onSelect = { chosenTab = it },
                    onOpenMenu = null,
                    count = { tabs[it] ?: 0 },
                    contentFocus = gridFocus.entry,
                    pillModifier = {
                        Modifier
                            .testTag(searchTabTag(it))
                            .focusProperties { up = fieldFocus }
                            .then(if (it == tab) Modifier.focusRequester(pillFocus) else Modifier)
                    },
                )
            }
            if (results.isEmpty()) {
                if (query.isBlank()) {
                    LibraryPrompt(searchIcon, EMPTY_SEARCH_TITLE, EMPTY_SEARCH_TEXT)
                } else {
                    LibraryPrompt(searchIcon, NO_RESULTS, NO_RESULTS_TEXT)
                }
                return@Column
            }
            TabContent(
                state = remember(tab, results) { SearchPage(tab, resultsIn(tab, results)) },
                key = { it.tab },
                order = { it.ordinal },
                modifier = Modifier.fillMaxSize(),
            ) { page, active ->
                val position = restore?.takeIf { active && it.tab == page.tab }
                val grid = rememberLazyGridState(position?.firstVisibleIndex ?: 0, position?.scrollOffset ?: 0)
                if (active && restore != null) {
                    LaunchedEffect(page) {
                        val index = page.results.indexOfFirst { it.key == position?.key }
                        withFrameNanos {}
                        if (index < 0) {
                            fieldFocus.requestFocusIfAttached()
                        } else if (!tileFocus.requestFocusIfAttached()) {
                            grid.scrollToItem(index)
                            withFrameNanos {}
                            if (!tileFocus.requestFocusIfAttached()) gridFocus.entry.requestFocusIfAttached()
                        }
                        restore = null
                    }
                }
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Fixed(SEARCH_COLUMNS),
                    contentPadding = PaddingValues(start = SEARCH_EDGE, end = SEARCH_EDGE, top = 18.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(GRID_GAP),
                    verticalArrangement = Arrangement.spacedBy(GRID_GAP),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (active) Modifier.focusRequester(gridFocus.group) else Modifier)
                        .focusRestorer()
                        .focusGroup(),
                ) {
                    itemsIndexed(page.results, key = { _, result -> result.key }) { index, result ->
                        ResultTile(
                            result = result,
                            hostId = hostId.orEmpty(),
                            imageLoader = imageLoader,
                            modifier = Modifier
                                .then(if (position?.key == result.key) Modifier.focusRequester(tileFocus) else Modifier)
                                .then(if (index < SEARCH_COLUMNS) gridFocus.firstRow(pillFocus) else Modifier),
                            onClick = {
                                if (result is SearchResult.Media || result is SearchResult.Game) {
                                    viewModel.returnTo = SearchPosition(
                                        page.tab, result.key, grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset,
                                    )
                                }
                                when (result) {
                                    is SearchResult.App -> viewModel.launch(result.app)
                                    is SearchResult.Media -> viewModel.open(result)
                                    is SearchResult.Game -> viewModel.open(result)
                                    is SearchResult.Video -> viewModel.play(result)
                                }
                            },
                        )
                    }
                }
            }
        }
        MessageBar(message, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun ResultTile(result: SearchResult, hostId: String, imageLoader: ImageLoader, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val click = when (result) {
        is SearchResult.App -> Modifier.tileClick(TileItem(result.app), onClick, "Launch")
        is SearchResult.Game -> Modifier.tileClick(TileItem(result.entry), onClick)
        is SearchResult.Media -> Modifier.footerHints(FooterHint.ok("Open")).tileClick(null, onClick)
        is SearchResult.Video -> Modifier.footerHints(FooterHint.ok("Play")).tileClick(null, onClick)
    }
    val focus = rememberCapsuleFocus(focused, SearchTile)
    val typeColor = if (focused) OverwatchColors.AccentLight else OverwatchColors.MenuIdle
    Column(
        modifier
            .testTag(searchResultTag(result))
            .heightIn(min = TILE_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .then(click),
    ) {
        Box(
            Modifier
                .padding(vertical = TILE_ART_MARGIN)
                .fillMaxWidth()
                .aspectRatio(HEADER_ASPECT)
                .clearAndSetSemantics {}
                .capsuleScale(focus)
                .capsuleDecor(focus, focused)
                .clip(RectangleShape)
                .background(OverwatchColors.Card),
        ) {
            ResultArt(result, hostId, imageLoader)
        }
        Text(
            text = result.title,
            color = if (focused) Color.White else OverwatchColors.Soft,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
        Row(Modifier.height(TYPE_ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            Image(
                imageVector = result.typeIcon,
                contentDescription = null,
                colorFilter = ColorFilter.tint(typeColor),
                modifier = Modifier.size(TYPE_ICON),
            )
            Text(
                text = result.typeLabel,
                color = typeColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.375.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TYPE_ICON_GAP),
            )
        }
    }
}

private val SearchResult.typeIcon: ImageVector
    get() = when (this) {
        is SearchResult.Game -> MenuItem.GAMES.icon
        is SearchResult.Media -> if (item.kind == PlexKind.MOVIE) MenuItem.MOVIES.icon else MenuItem.TV_SHOWS.icon
        is SearchResult.App -> MenuItem.APPS.icon
        is SearchResult.Video -> MenuItem.YOUTUBE.icon
    }

@Composable
private fun ResultArt(result: SearchResult, hostId: String, imageLoader: ImageLoader) {
    when (result) {
        is SearchResult.App -> BannerArt(result.app, OverwatchColors.Pill, imageLoader, TILE_ART_STYLE, Modifier.fillMaxSize())
        is SearchResult.Video -> VideoThumb(result.video.videoId, ThumbKind.CARD, result.video.title, imageLoader, Modifier.fillMaxSize())
        is SearchResult.Media -> {
            val item = result.item.displayItem()
            val path = if (item.kind == PlexKind.EPISODE) episodePath(item) ?: widePath(item) else widePath(item)
            ArtOrName(path?.let { PlexArt(it, PlexArtSizes.WIDE) }, item.title, imageLoader)
        }
        is SearchResult.Game -> CustomArtwork(LocalArtwork.current[result.entry.key]?.get(GridKind.HEADER), result.entry.title, imageLoader) {
            ArtOrName(gameHeader(result.entry, hostId), result.entry.title, imageLoader)
        }
    }
}

private fun gameHeader(entry: GameEntry, hostId: String): Any? = when {
    entry.artAppId != null -> SteamArt(entry.artAppId, SteamArtKind.HEADER)
    entry.hostApp != null -> HostAppArt(hostId, entry.hostApp.appId)
    else -> null
}

@Composable
private fun ArtOrName(model: Any?, name: String, imageLoader: ImageLoader) {
    var failed by remember(model) { mutableStateOf(model == null) }
    if (failed) {
        Box(Modifier.fillMaxSize().padding(7.5.dp), contentAlignment = Alignment.Center) {
            Text(
                text = name,
                color = OverwatchColors.Text,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        AsyncImage(
            model = model,
            contentDescription = name,
            imageLoader = imageLoader,
            onError = { failed = true },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun Modifier.searchFieldKeys(onDown: () -> Unit): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    return onPreviewKeyEvent { event ->
        val isKeyDown = event.type == KeyEventType.KeyDown
        when (event.key) {
            Key.DirectionDown -> true.also { if (isKeyDown) onDown() }
            Key.DirectionCenter -> true.also { if (isKeyDown) keyboard?.show() }
            else -> false
        }
    }
}

/** Steam's search bar: borderless and square, white while focused, light grey holding text, clear when idle and empty. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        focused -> Color.White
        query.isNotEmpty() -> OverwatchColors.MenuIdle
        else -> Color.Transparent
    }
    val iconColor = if (fill == Color.Transparent) OverwatchColors.MenuLabel else OverwatchColors.Deep
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = OverwatchColors.Deep, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
        cursorBrush = SolidColor(Color.Black),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }, onDone = { onSubmit() }),
        modifier = modifier
            .fillMaxWidth()
            .height(FIELD_HEIGHT)
            .footerHints(FooterHint.ok("Keyboard"))
            .onFocusChanged { focused = it.isFocused }
            .searchFieldKeys(onDown)
            .background(fill),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxSize().padding(horizontal = SEARCH_EDGE),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    imageVector = searchIcon,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(iconColor),
                    modifier = Modifier.size(FIELD_ICON),
                )
                Box(Modifier.padding(start = FIELD_ICON_INSET).weight(1f)) {
                    if (query.isEmpty()) Text(SEARCH_PLACEHOLDER, color = if (focused) OverwatchColors.Pill else OverwatchColors.MenuIdle, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                    inner()
                }
            }
        },
    )
}
