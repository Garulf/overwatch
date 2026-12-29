package com.garulf.overwatch.cameras.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchColors

private const val FOCUS_ATTEMPTS = 20
private const val COLUMNS = 6
internal const val LARGE_TILES = 2
private const val SMALL_PER_ROW = 3
private val CONTENT_WIDTH = 804.dp
private val GAP = 8.dp
private val OUTLINE_ROOM = 4.dp
private const val FIRST_TILE_ITEM = 1

private fun cameraKey(id: String) = "camera:$id"
private fun clipKey(id: String) = "clip:$id"

internal fun startsRow(index: Int): Boolean =
    if (index < LARGE_TILES) index == 0 else (index - LARGE_TILES) % SMALL_PER_ROW == 0

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CamerasScreen(
    state: CameraPageState,
    overlayOpen: Boolean,
    returnTo: String?,
    clipAge: (Clip) -> String,
    thumb: @Composable (Clip, Modifier) -> Unit,
    tile: @Composable (Camera) -> TileLook,
    onOpenMenu: () -> Unit,
    onOpenCamera: (Camera) -> Unit,
    onOpenClip: (Clip) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cameras = state.cameras.orEmpty()
    val clips = state.clips.orEmpty()
    val grid = rememberLazyGridState()
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var screenHasFocus by remember { mutableStateOf(false) }
    val restoreFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val target = remember(cameras, clips, focusedKey) {
        val shown = cameras.map { cameraKey(it.id) } + clips.map { clipKey(it.id) }
        focusedKey?.takeIf { it in shown } ?: shown.firstOrNull()
    }
    val hasTarget = target != null
    val focusLost = focusedKey != null && focusedKey != target

    LaunchedEffect(hasTarget, focusLost) {
        val requester = if (hasTarget) restoreFocus else emptyFocus
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || (!hasTarget && screenHasFocus)) return@LaunchedEffect
            if (requester.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    LaunchedEffect(returnTo) {
        val index = cameras.indexOfFirst { it.id == returnTo }
        if (index < 0) return@LaunchedEffect
        focusedKey = cameraKey(cameras[index].id)
        grid.scrollToItem(FIRST_TILE_ITEM + index)
        withFrameNanos {}
        restoreFocus.requestFocusIfAttached()
    }

    Box(
        modifier
            .fillMaxSize()
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .focusRestorer { if (hasTarget) restoreFocus else emptyFocus }
            .focusGroup(),
        contentAlignment = if (interfaceStyle() == InterfaceStyle.NEXT) Alignment.TopStart else Alignment.TopCenter,
    ) {
        if (cameras.isEmpty()) {
            EmptyPage(state, onOpenMenu, Modifier.focusRequester(emptyFocus))
            return@Box
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = grid,
            contentPadding = PaddingValues(top = 14.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(GAP),
            verticalArrangement = Arrangement.spacedBy(GAP),
            modifier = Modifier.width(CONTENT_WIDTH),
        ) {
            item(key = "clips", span = { GridItemSpan(COLUMNS) }, contentType = "clips") {
                ClipRow(state, target, restoreFocus, clipAge, thumb, onOpenMenu, onOpenClip) { focusedKey = clipKey(it.id) }
            }
            itemsIndexed(
                cameras,
                key = { _, camera -> cameraKey(camera.id) },
                span = { index, _ -> GridItemSpan(COLUMNS / if (index < LARGE_TILES) LARGE_TILES else SMALL_PER_ROW) },
                contentType = { _, _ -> "camera" },
            ) { index, camera ->
                CameraTile(
                    camera = camera,
                    look = if (camera.off) null else tile(camera),
                    onOpen = { onOpenCamera(camera) },
                    onFocused = { focusedKey = cameraKey(camera.id) },
                    modifier = Modifier
                        .then(if (cameraKey(camera.id) == target) Modifier.focusRequester(restoreFocus) else Modifier)
                        .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { startsRow(index) }) },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ClipRow(
    state: CameraPageState,
    target: String?,
    restoreFocus: FocusRequester,
    clipAge: (Clip) -> String,
    thumb: @Composable (Clip, Modifier) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenClip: (Clip) -> Unit,
    onFocused: (Clip) -> Unit,
) {
    val clips = state.clips.orEmpty()
    if (clips.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(CLIP_HEIGHT), contentAlignment = Alignment.CenterStart) {
            Text(state.clipText(), color = OverwatchColors.Muted, fontSize = 12.sp)
        }
        return
    }
    val entry = remember { FocusRequester() }
    var lastFocused by rememberSaveable { mutableStateOf<String?>(null) }
    val entryClip = clips.firstOrNull { it.id == lastFocused } ?: clips.first()
    val names = remember(state.cameras) { state.cameras.orEmpty().associate { it.id to it.name } }
    LazyRow(
        Modifier
            .requiredWidth(CONTENT_WIDTH + OUTLINE_ROOM * 2).height(CLIP_HEIGHT)
            .focusProperties { onEnter = { entry.requestFocusIfAttached() } }.focusGroup(),
        contentPadding = PaddingValues(horizontal = OUTLINE_ROOM),
        horizontalArrangement = Arrangement.spacedBy(GAP),
    ) {
        itemsIndexed(clips, key = { _, clip -> clip.id }, contentType = { _, _ -> "clip" }) { index, clip ->
            ClipCard(
                clip = clip,
                cameraName = names[clip.camera] ?: clip.camera,
                age = clipAge(clip),
                thumb = thumb,
                onOpen = { onOpenClip(clip) },
                onFocused = {
                    lastFocused = clip.id
                    onFocused(clip)
                },
                modifier = Modifier
                    .then(if (clip === entryClip) Modifier.focusRequester(entry) else Modifier)
                    .then(if (clipKey(clip.id) == target) Modifier.focusRequester(restoreFocus) else Modifier)
                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { index == 0 }) },
            )
        }
    }
}

private fun CameraPageState.clipText() = when {
    error != null -> error
    clipsFailed -> CLIPS_FAILED
    clips == null -> CLIPS_LOADING
    else -> CLIPS_NONE
}

@Composable
private fun EmptyPage(state: CameraPageState, onOpenMenu: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .footerHints(FooterHint.hidden(FooterButton.Ok))
            .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        val text = state.error ?: if (state.cameras == null) CAMERAS_LOADING else CAMERAS_NONE
        Text(text, color = OverwatchColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 48.dp))
    }
}
