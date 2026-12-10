package com.garulf.overwatch.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.home.AppCapsule
import com.garulf.overwatch.home.GameCapsule
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.home.HomeShelf
import com.garulf.overwatch.home.MediaCapsule
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.VideoCapsule
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.requestFocusIfAttached

private const val PLACEHOLDER = "Search apps, Plex, games and videos"
private const val NO_MATCH = "No matches"
private const val GAME_LABEL = "GAME"
private const val VIDEO_LABEL = "VIDEO"

private fun kindLabel(item: PlexItem) = if (item.kind == PlexKind.SHOW) "SHOW" else "MOVIE"

@Composable
fun SearchScreen(viewModel: SearchViewModel, imageLoader: ImageLoader) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    var focusedIndex by remember { mutableStateOf(-1) }

    DisposableEffect(viewModel) { onDispose { viewModel.setQuery("") } }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        fieldFocus.requestFocusIfAttached()
    }

    Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
        Column(Modifier.fillMaxSize().padding(start = 27.dp, end = 27.dp, top = 28.dp)) {
            SearchField(
                query = query,
                onQueryChange = viewModel::setQuery,
                onSubmit = { resultsFocus.requestFocusIfAttached() },
                modifier = Modifier.focusRequester(fieldFocus),
            )
            Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                if (query.isNotBlank() && results.isEmpty()) {
                    Text(text = NO_MATCH, color = OverwatchColors.Muted, fontSize = 12.sp)
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(HomeShelf.gap),
                    modifier = Modifier.focusRequester(resultsFocus).focusRestorer(),
                ) {
                    itemsIndexed(results, key = { _, result -> result.key }) { index, result ->
                        val track = Modifier.onFocusChanged {
                            if (it.hasFocus) {
                                focusedIndex = index
                            } else if (focusedIndex == index) {
                                focusedIndex = -1
                            }
                        }
                        val style = resultStyle(focused = index == focusedIndex)
                        when (result) {
                            is SearchResult.App -> AppCapsule(
                                app = result.app,
                                style = style,
                                imageLoader = imageLoader,
                                onClick = { viewModel.launch(result.app) },
                                modifier = track,
                            )
                            is SearchResult.Media -> MediaCapsule(
                                entry = remember(result.item) {
                                    MediaShelfEntry(result.item, lastUsedAt = 0, tag = kindLabel(result.item))
                                },
                                style = style,
                                imageLoader = imageLoader,
                                onClick = { viewModel.open(result) },
                                modifier = track,
                            )
                            is SearchResult.Game -> GameCapsule(
                                entry = result.entry,
                                hostId = hostId.orEmpty(),
                                style = style,
                                imageLoader = imageLoader,
                                onClick = { viewModel.open(result) },
                                modifier = track,
                                tag = GAME_LABEL,
                            )
                            is SearchResult.Video -> VideoCapsule(
                                video = result.video,
                                style = style,
                                imageLoader = imageLoader,
                                onClick = { viewModel.play(result) },
                                modifier = track,
                                tag = VIDEO_LABEL,
                            )
                        }
                    }
                }
            }
        }
        MessageBar(message, Modifier.align(Alignment.BottomCenter))
    }
}

private fun resultStyle(focused: Boolean) =
    CapsuleStyle(HomeShelf.portraitWidth, HomeShelf.height, hero = false, focused = focused, tint = OverwatchColors.Pill)

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val ringColor = if (focused) OverwatchColors.Accent else OverwatchColors.Pill
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = OverwatchColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(OverwatchColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }, onDone = { onSubmit() }),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isKeyDown = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionDown -> true.also { if (isKeyDown) onSubmit() }
                    Key.DirectionCenter -> true.also { if (isKeyDown) keyboard?.show() }
                    else -> false
                }
            }
            .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
            .border(1.dp, ringColor, RoundedCornerShape(8.dp)),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (query.isEmpty()) Text(PLACEHOLDER, color = OverwatchColors.Muted, fontSize = 17.sp)
                inner()
            }
        },
    )
}
