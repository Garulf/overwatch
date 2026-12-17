package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import coil3.ImageLoader
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.home.PortraitAppArt
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.ui.CapsuleBadge
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.CAPSULE_BADGE_INSET
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.theme.OverwatchColors

const val GAME_ASPECT = 1.5f

fun gameTag(key: String) = "game-$key"

@Composable
fun GameCard(
    entry: LibraryGame,
    width: Dp,
    hostId: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val model = LocalArtwork.current[entry.key]?.get(GridKind.COVER) ?: when (entry) {
        is NativeGame -> entry.app.artKey(ArtKind.ICON)
        is GameEntry -> entry.capsuleModel(hostId.orEmpty())
    }
    val glow = rememberArtGlow(model, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Box(
        modifier
            .testTag(gameTag(entry.key))
            .widthIn(max = width)
            .aspectRatio(1f / GAME_ASPECT)
            .capsuleFocus(focused, glow)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Card)
            .tileClick(TileItem(entry), onClick),
    ) {
        when (entry) {
            is NativeGame -> PortraitAppArt(entry.app, imageLoader)
            is GameEntry -> {
                GameCapsuleArt(entry, imageLoader, Modifier.fillMaxSize(), hostId = hostId.orEmpty())
                MoonlightBadge(entry)
            }
        }
    }
}

@Composable
internal fun BoxScope.MoonlightBadge(game: GameEntry) {
    if (game.target is StreamTarget.PerGame) {
        CapsuleBadge("Moonlight", OverwatchColors.AccentLight, Modifier.align(Alignment.BottomEnd).padding(CAPSULE_BADGE_INSET))
    }
}
