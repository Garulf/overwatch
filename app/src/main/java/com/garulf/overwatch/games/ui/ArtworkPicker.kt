package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridGame
import com.garulf.overwatch.games.GridKeyException
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.GridPage
import com.garulf.overwatch.games.normalizeTitle
import com.garulf.overwatch.settings.ui.FieldDecoration
import com.garulf.overwatch.settings.ui.fieldCursor
import com.garulf.overwatch.settings.ui.fieldTextStyle
import com.garulf.overwatch.settings.ui.settingsFieldFill
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.modal.MenuCheck
import com.garulf.overwatch.ui.modal.MenuRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ArtworkPicker(
    title: String,
    kinds: List<GridKind>,
    selected: Map<GridKind, String>,
    imageLoader: ImageLoader,
    search: suspend (String) -> List<GridGame>,
    choices: suspend (GridGame, GridKind, Int) -> GridPage,
    onSave: suspend (GridKind, String?) -> Unit,
    onSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    var kind by remember(kinds) { mutableStateOf(kinds.first()) }
    var query by remember(title) { mutableStateOf(title) }
    val tab = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    fun save(slot: GridKind, url: String?) {
        if (saving || selected[slot] == url) return
        saving = true
        saveError = false
        scope.launch {
            try {
                onSave(slot, url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                saveError = true
            } finally {
                saving = false
            }
        }
    }

    val term = query.trim()
    var retry by remember { mutableIntStateOf(0) }
    val matches = loadGrid(term to retry) {
        if (term != title) delay(350)
        if (term.isEmpty()) emptyList() else search(term)
    }
    val games = matches?.getOrNull().orEmpty()
    var game by remember(games, term) {
        val normalized = normalizeTitle(term)
        mutableStateOf(games.singleOrNull { normalized.isNotEmpty() && normalizeTitle(it.name) == normalized })
    }
    LaunchedEffect(Unit) { tab.requestFocusIfAttached() }
    BackHandler { if (!saving) onDismiss() }
    FooterScreenHints(listOf(FooterHint.back("Done")), FooterLevel.Modal) {
        Column(
            Modifier.fillMaxSize().libraryBackground().padding(bottom = FOOTER_HEIGHT).padding(horizontal = 27.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Change Artwork", color = OverwatchColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(title, color = OverwatchColors.MenuLabel, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (saving) Note("Saving...")
                if (saveError) Note("Couldn't save artwork. Try again.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(0.28f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Note("Search SteamGridDB")
                    ArtworkSearch(query, tab) { query = it }
                    key(games) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                            items(games, key = { it.id }) { match ->
                                MenuRow(
                                    match.name,
                                    onClick = { game = match; tab.requestFocusIfAttached() },
                                    check = if (game == match) MenuCheck.CHECKED else MenuCheck.UNCHECKED,
                                    tag = if (games.count { it.name == match.name } > 1) "#${match.id}" else null,
                                )
                            }
                        }
                    }
                }
                Column(Modifier.weight(0.72f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        kinds.forEach { option ->
                            TabPill(
                                label = option.name,
                                selected = option == kind,
                                modifier = if (option == kind) Modifier.focusRequester(tab) else Modifier,
                                onClick = { kind = option },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        MenuRow(
                            "Use automatic",
                            onClick = { save(kind, null) },
                            modifier = Modifier.width(138.dp),
                            check = if (selected[kind] == null) MenuCheck.CHECKED else MenuCheck.UNCHECKED,
                        )
                    }
                    val match = game
                    when {
                        term.isEmpty() -> Note("Enter a title to search.")
                        matches == null -> Note("Searching SteamGridDB...")
                        matches.isFailure -> GridProblem(matches.exceptionOrNull(), onSettings) { tab.requestFocusIfAttached(); retry++ }
                        games.isEmpty() -> Note("No matches. Try another title.")
                        match == null -> Note("Choose a title to see its artwork.")
                        else -> key(match, kind) {
                            Gallery(match, kind, selected[kind], imageLoader, choices, tab, onSettings) { save(kind, it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> loadGrid(request: Any, load: suspend () -> T): Result<T>? {
    var result by remember(request) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(request) {
        result = try {
            Result.success(load())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    return result
}

@Composable
private fun ArtworkSearch(text: String, tab: FocusRequester, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val submit = {
        keyboard?.hide()
        if (!focus.moveFocus(FocusDirection.Down)) tab.requestFocusIfAttached()
    }
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = fieldTextStyle(focused),
        cursorBrush = fieldCursor(focused),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .footerHints(FooterHint.ok("Edit"))
            .onPreviewKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionCenter -> true.also { if (down) keyboard?.show() }
                    Key.DirectionDown -> true.also { if (down) submit() }
                    else -> false
                }
            }
            .settingsFieldFill(focused),
        decorationBox = { FieldDecoration("Search for a title", text.isEmpty(), it) },
    )
}

@Composable
private fun Gallery(
    game: GridGame,
    kind: GridKind,
    selected: String?,
    imageLoader: ImageLoader,
    choices: suspend (GridGame, GridKind, Int) -> GridPage,
    tab: FocusRequester,
    onSettings: () -> Unit,
    onPick: (String) -> Unit,
) {
    var page by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    val response = loadGrid(page to retry) { choices(game, kind, page) }
    val art = response?.getOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                response == null -> Note("Loading artwork...")
                art == null -> GridProblem(response.exceptionOrNull(), onSettings) { tab.requestFocusIfAttached(); retry++ }
                art.urls.isEmpty() -> Note(if (page > 0 || art.hasMore) "No artwork on this page." else "No artwork found. Try another title.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (kind == GridKind.COVER) 105.dp else 180.dp),
                    contentPadding = PaddingValues(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(art.urls, key = { _, url -> url }) { index, url ->
                        ArtworkPreview(url, kind, index, selected == url, imageLoader) { onPick(url) }
                    }
                }
            }
        }
        if (page > 0 || art?.hasMore == true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 0) MenuRow("Previous page", { tab.requestFocusIfAttached(); page-- }, Modifier.width(112.dp))
                Note("Page ${page + 1}")
                if (art?.hasMore == true) MenuRow("Next page", { tab.requestFocusIfAttached(); page++ }, Modifier.width(112.dp))
            }
        }
    }
}

@Composable
private fun ArtworkPreview(url: String, kind: GridKind, index: Int, current: Boolean, imageLoader: ImageLoader, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var loaded by remember(attempt) { mutableStateOf<Boolean?>(null) }
    Box(
        Modifier.aspectRatio(kind.size.width.toFloat() / kind.size.height)
            .focusOutline(focused, OverwatchColors.Accent)
            .background(OverwatchColors.Card)
            .semantics { selected = current }
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null) {
                if (loaded == false) attempt++ else if (loaded == true) onPick()
            },
        contentAlignment = Alignment.Center,
    ) {
        key(attempt) {
            AsyncImage(
                model = url,
                imageLoader = imageLoader,
                contentDescription = "${kind.name.lowercase()} ${index + 1}",
                contentScale = if (kind == GridKind.LOGO) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
                onError = { loaded = false },
            )
        }
        if (loaded != true) Note(if (loaded == false) "Retry" else "Loading...")
        if (current) {
            Text(
                "Current", color = OverwatchColors.Text, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).background(OverwatchColors.GreenDark).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun GridProblem(error: Throwable?, onSettings: () -> Unit, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (error is GridKeyException) {
            Note(if (error.missing) "Add a SteamGridDB API key in Integrations." else "SteamGridDB rejected your API key.")
            MenuRow("Open Integrations", onSettings, Modifier.width(160.dp))
        } else {
            Note("Couldn't reach SteamGridDB.")
            MenuRow("Retry", onRetry, Modifier.width(100.dp))
        }
    }
}

@Composable
private fun Note(message: String) {
    Text(message, color = OverwatchColors.MenuLabel, fontSize = 12.sp)
}
