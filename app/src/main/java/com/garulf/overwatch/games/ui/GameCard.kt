package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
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
    entry: GameEntry,
    width: Dp,
    hostId: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val glow = rememberArtGlow(entry.capsuleModel(hostId.orEmpty()), imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Box(
        modifier
            .testTag(gameTag(entry.key))
            .size(width, width * GAME_ASPECT)
            .capsuleFocus(focused, glow)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Card)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        GameCapsuleArt(entry, imageLoader, Modifier.fillMaxSize(), hostId = hostId.orEmpty())
        if (focused && entry.target is StreamTarget.PerGame) {
            CapsuleBadge("PC", OverwatchColors.AccentLight, Modifier.align(Alignment.BottomEnd).padding(CAPSULE_BADGE_INSET))
        }
    }
}
