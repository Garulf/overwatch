package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.CustomArtwork
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.AppIcon
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.theme.OverwatchColors

private val ICON_SIZE = 36.dp
private val LABEL_SIZE = 11.sp
private val PADDING = 10.dp
private val GAP = 8.dp

/**
 * A 16:9 app tile whose width comes from [modifier]. It asks for the banner only. The label shows on the
 * tinted card until the banner has loaded and the icon joins it once the banner fails, so a tile
 * with a banner makes one art request.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppTile(
    app: LaunchableApp,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    okLabel: String = "Open",
    onOpenMenu: (() -> Unit)? = null,
    allowOptions: Boolean = true,
    onFocusChange: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val header = LocalArtwork.current[app.itemKey]?.get(GridKind.HEADER)
    val glow = rememberArtGlow(header ?: app.artKey(ArtKind.BANNER), imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .capsuleFocus(focused, glow)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .onPreviewKeyEvent { event -> consumeLeft(event, onOpenMenu) }
            .clip(RectangleShape)
            .tileClick(if (allowOptions) TileItem(app) else null, onClick, okLabel),
    ) {
        CustomArtwork(header, app.label, imageLoader) {
            AutomaticAppTile(app, imageLoader)
        }
    }
}

@Composable
private fun AutomaticAppTile(app: LaunchableApp, imageLoader: ImageLoader) {
    var bannerLoaded by remember(app.packageName, app.lastUpdateTime) { mutableStateOf(false) }
    var bannerFailed by remember(app.packageName, app.lastUpdateTime) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        TileBackdrop(app, imageLoader, showLabel = !bannerLoaded, showIcon = bannerFailed)
        if (!bannerFailed) {
            AsyncImage(
                model = app.artKey(ArtKind.BANNER),
                contentDescription = app.label,
                imageLoader = imageLoader,
                onLoading = { bannerLoaded = false },
                onSuccess = { bannerLoaded = true; bannerFailed = false },
                onError = { bannerLoaded = false; bannerFailed = true },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TileBackdrop(app: LaunchableApp, imageLoader: ImageLoader, showLabel: Boolean, showIcon: Boolean) {
    val tint = Brush.linearGradient(listOf(lerp(OverwatchColors.Pill, Color.Black, 0.6f), OverwatchColors.Pill))
    if (!showLabel) {
        Box(Modifier.fillMaxSize().background(tint))
        return
    }
    Row(
        modifier = Modifier.fillMaxSize().background(tint).padding(horizontal = PADDING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GAP),
    ) {
        if (showIcon) AppIcon(app, imageLoader, Modifier.size(ICON_SIZE))
        Text(
            text = app.label,
            color = OverwatchColors.Text,
            fontSize = LABEL_SIZE,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
