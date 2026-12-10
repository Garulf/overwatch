package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.theme.OverwatchColors

const val GAME_ASPECT = 1.5f
private const val FOCUSED_SCALE = 1.05f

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
    Box(
        modifier
            .testTag(gameTag(entry.key))
            .size(width, width * GAME_ASPECT)
            .scale(if (focused) FOCUSED_SCALE else 1f)
            .focusOutline(focused)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clip(RectangleShape)
            .background(OverwatchColors.Card)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        GameCapsuleArt(entry, imageLoader, Modifier.fillMaxSize(), hostId = hostId.orEmpty())
        if (entry.target is StreamTarget.PerGame) PcBadge(Modifier.align(Alignment.BottomStart).padding(4.dp))
    }
}

@Composable
private fun PcBadge(modifier: Modifier) {
    Text(
        text = "PC",
        color = OverwatchColors.AccentLight,
        fontSize = 5.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.1.sp,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
            .padding(horizontal = 3.dp, vertical = 2.dp),
    )
}
