package com.garulf.overwatch.cameras.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.TileState
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

internal const val PICTURE_SHAPE = 16f / 9f
private const val STALE_ALPHA = 0.45f
private val LABEL_SHADE = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))

internal class TileLook(
    val state: TileState<ImageBitmap>,
    val clock: () -> Long,
    val video: @Composable (Modifier) -> Unit = {},
)

internal fun cameraTileTag(id: String) = "camera-tile-$id"

@Composable
internal fun CameraTile(camera: Camera, look: TileLook?, onOpen: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val hint = if (camera.off) FooterHint.hidden(FooterButton.Ok) else FooterHint.ok("Full screen")
    Box(
        modifier
            .testTag(cameraTileTag(camera.id))
            .fillMaxWidth()
            .aspectRatio(PICTURE_SHAPE)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .focusOutline(focused, glow = LocalAccent.current)
            .background(Color.Black)
            .footerHints(hint)
            .clickable(interactionSource = null, indication = null) { if (!camera.off) onOpen() },
    ) {
        if (look == null) Notice(CAMERA_OFF) else CameraPicture(look, Modifier.fillMaxSize())
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(LABEL_SHADE).padding(start = 9.dp, end = 9.dp, top = 14.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                camera.name, color = OverwatchColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (!camera.detecting) Image(notDetectingIcon, contentDescription = "Detection is off", Modifier.size(12.dp))
            if (look != null) PictureLabel(look)
        }
    }
}

@Composable
internal fun CameraPicture(look: TileLook, modifier: Modifier = Modifier) {
    val state = look.state
    Box(modifier.background(Color.Black)) {
        look.video(Modifier.fillMaxSize())
        if (state.live) return@Box
        Box(Modifier.fillMaxSize().background(Color.Black))
        val picture = state.picture
        if (picture != null && !state.offline) {
            Image(
                picture, contentDescription = null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit, alpha = if (state.stale) STALE_ALPHA else 1f,
            )
        }
        if (state.offline) Notice(CAMERA_OFFLINE)
    }
}

@Composable
internal fun Notice(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = OverwatchColors.Muted, fontSize = 12.sp)
    }
}

@Composable
internal fun PictureLabel(look: TileLook) {
    val state = look.state
    when {
        state.live -> Text(CAMERA_LIVE, color = OverwatchColors.StatGreen, fontSize = 10.sp)
        state.offline || state.picture == null -> Unit
        else -> {
            val now by produceState(look.clock(), look) {
                while (true) {
                    value = look.clock()
                    delay(1_000)
                }
            }
            Text(pictureAge(now - state.pictureAt), color = OverwatchColors.MenuIdle, fontSize = 10.sp)
        }
    }
}
