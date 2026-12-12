package com.garulf.overwatch.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppTile
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.flow.StateFlow

const val APPS_ROW_TAG = "apps-row"

fun appsTileTag(key: String) = "apps-tile-$key"

const val ALL_APPS_KEY = "all-apps"

private val ROW_START = 27.dp
private val TILE_GAP = 9.dp
private val TILE_WIDTH = 160.dp
private val TILE_HEIGHT = 90.dp
private val HEADING_HEIGHT = 24.dp
private val LABEL_HEIGHT = 24.dp
private const val LABEL_FADE_MS = 140

/** The block's height: heading, the gap above the tiles, the tiles and the reserved name line. */
val APPS_ROW_HEIGHT: Dp = HEADING_HEIGHT + TILE_GAP + TILE_HEIGHT + LABEL_HEIGHT

private val headingStyle = TextStyle(
    color = OverwatchColors.Soft.copy(alpha = 0.85f),
    fontSize = 20.sp,
    fontWeight = FontWeight.Medium,
)

/** Where focus lands when it enters the apps row: the remembered tile while it is composed, else the row. */
class AppsFocus {
    internal val row = FocusRequester()
    internal var rememberedTile: () -> FocusRequester? = { null }
    internal var attached = false

    /** Null until the rail exists, so a move toward the row before then is cancelled. */
    fun destination(): FocusRequester? = if (attached) rememberedTile() ?: row else null

    fun requestFocus(): Boolean = rememberedTile()?.requestFocusIfAttached() == true || row.requestFocusIfAttached()
}

private class TileMemory(var key: String?, var index: Int) {
    fun target(keys: List<String>): String? =
        key?.takeIf { it in keys } ?: keys.getOrNull(index.coerceAtMost(keys.lastIndex))
}

/**
 * Home's apps row: a heading over a rail of 16:9 app tiles ending in an "All apps" tile. Until [armed]
 * it is only an empty block of the same height, so the first Home frame never loads app art.
 * [onUp] moves focus back to the band and returns whether it did.
 */
@Composable
fun AppsRow(
    apps: StateFlow<List<LaunchableApp>?>,
    armed: () -> Boolean,
    imageLoader: ImageLoader,
    focus: AppsFocus,
    onUp: () -> Boolean,
    onOpenApp: (LaunchableApp) -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenMenu: () -> Unit,
    isActive: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val loaded = if (armed()) apps.collectAsStateWithLifecycle().value else null
    val list = loaded
    if (list == null) {
        Spacer(modifier.testTag(APPS_ROW_TAG).fillMaxWidth().height(APPS_ROW_HEIGHT))
        return
    }
    Column(modifier.testTag(APPS_ROW_TAG).fillMaxWidth()) {
        Text(
            text = "Apps",
            style = headingStyle,
            modifier = Modifier.padding(start = ROW_START).height(HEADING_HEIGHT),
        )
        Spacer(Modifier.height(TILE_GAP))
        TileRail(list, imageLoader, focus, onUp, onOpenApp, onOpenAllApps, onOpenMenu, isActive)
    }
}

@Composable
private fun TileRail(
    apps: List<LaunchableApp>,
    imageLoader: ImageLoader,
    focus: AppsFocus,
    onUp: () -> Boolean,
    onOpenApp: (LaunchableApp) -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenMenu: () -> Unit,
    isActive: () -> Boolean,
) {
    val memory = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
        save = { listOf(it.key, it.index) },
        restore = { TileMemory(it[0] as String?, it[1] as Int) },
    )) { TileMemory(null, 0) }
    val keys = remember(apps) { apps.map { it.packageName } + ALL_APPS_KEY }
    val currentKeys by rememberUpdatedState(keys)
    val requesters = remember { HashMap<String, FocusRequester>() }
    DisposableEffect(focus) {
        val remembered = { memory.target(currentKeys)?.let(requesters::get) }
        focus.rememberedTile = remembered
        focus.attached = true
        onDispose {
            focus.attached = false
            if (focus.rememberedTile === remembered) focus.rememberedTile = { null }
        }
    }
    val currentOnUp by rememberUpdatedState(onUp)
    val currentOnOpenMenu by rememberUpdatedState(onOpenMenu)
    val listState = rememberLazyListState()
    var rowHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(keys) {
        withFrameNanos {}
        withFrameNanos {}
        if (rowHasFocus || !isActive()) return@LaunchedEffect
        val target = memory.target(keys)?.let(keys::indexOf)?.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) listState.scrollToItem(target)
        repeat(2) {
            withFrameNanos {}
            if (requesters[keys[target]]?.requestFocusIfAttached() == true) return@LaunchedEffect
        }
        focus.row.requestFocusIfAttached()
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = ROW_START),
        horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
        modifier = Modifier
            .fillMaxWidth()
            .height(TILE_HEIGHT + LABEL_HEIGHT)
            .focusRequester(focus.row)
            .onFocusChanged { rowHasFocus = it.hasFocus }
            .focusGroup(),
    ) {
        itemsIndexed(keys, key = { _, key -> key }, contentType = { _, key -> if (key == ALL_APPS_KEY) "all" else "app" }) { index, key ->
            val requester = remember { FocusRequester() }
            DisposableEffect(key) {
                requesters[key] = requester
                onDispose { requesters.remove(key, requester) }
            }
            var focused by remember { mutableStateOf(false) }
            val tileModifier = Modifier
                .width(TILE_WIDTH)
                .testTag(appsTileTag(key))
                .focusRequester(requester)
                .focusProperties {
                    down = FocusRequester.Cancel
                    left = if (index == 0) FocusRequester.Cancel else requesters[keys[index - 1]] ?: FocusRequester.Default
                    right = if (index == keys.lastIndex) FocusRequester.Cancel else requesters[keys[index + 1]] ?: FocusRequester.Default
                }
                .onPreviewKeyEvent { event ->
                    when {
                        event.key == Key.DirectionUp -> event.type == KeyEventType.KeyDown && currentOnUp()
                        index == 0 -> consumeLeft(event, currentOnOpenMenu)
                        else -> false
                    }
                }
            val onFocusChange = { isFocused: Boolean ->
                focused = isFocused
                if (isFocused) {
                    memory.key = key
                    memory.index = index
                }
            }
            val app = apps.getOrNull(index)
            Column {
                if (app != null) {
                    AppTile(app, imageLoader, onClick = { onOpenApp(app) }, modifier = tileModifier, onFocusChange = onFocusChange)
                } else {
                    AllAppsTile(onClick = onOpenAllApps, modifier = tileModifier, onFocusChange = onFocusChange)
                }
                FocusedName(app?.label ?: "All apps", visible = focused)
            }
        }
    }
}

@Composable
private fun FocusedName(name: String, visible: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(LABEL_FADE_MS), label = "appsRowName")
    Box(Modifier.height(LABEL_HEIGHT).width(TILE_WIDTH), contentAlignment = Alignment.CenterStart) {
        Text(
            text = name,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer { this.alpha = alpha },
        )
    }
}

@Composable
private fun AllAppsTile(onClick: () -> Unit, onFocusChange: (Boolean) -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .capsuleFocus(focused)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Pill)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Image(imageVector = gridGlyph, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = "All apps",
                color = OverwatchColors.Text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val gridGlyph = ImageVector.Builder(
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    listOf("M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z").forEach { fill(it, OverwatchColors.Text) }
}.build()
