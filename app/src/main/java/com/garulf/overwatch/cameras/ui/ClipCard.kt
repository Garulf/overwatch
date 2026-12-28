package com.garulf.overwatch.cameras.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

private val CLIP_WIDTH = 132.dp
private val CLIP_PICTURE_HEIGHT = 74.dp
internal val CLIP_HEIGHT = 91.dp
private val ALERT_RED = Color(0xFFE5484D)
private val BADGE = Color.Black.copy(alpha = 0.6f)

internal fun clipTag(id: String) = "camera-clip-$id"

@Composable
internal fun ClipCard(
    clip: Clip,
    cameraName: String,
    age: String,
    thumb: @Composable (Clip, Modifier) -> Unit,
    onOpen: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .testTag(clipTag(clip.id))
            .width(CLIP_WIDTH)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .footerHints(FooterHint.ok("Play"))
            .clickable(interactionSource = null, indication = null, onClick = onOpen),
    ) {
        Box(
            Modifier.fillMaxWidth().height(CLIP_PICTURE_HEIGHT)
                .focusOutline(focused, glow = LocalAccent.current)
                .background(OverwatchColors.Card),
        ) {
            thumb(clip, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(18.dp).background(BADGE, CircleShape), Alignment.Center) {
                Image(objectIcon(clip.objects), contentDescription = clip.objects.firstOrNull()?.replace('_', ' '), Modifier.size(12.dp))
            }
            if (clip.alert) AlertMark(Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                cameraName, color = if (focused) OverwatchColors.Text else OverwatchColors.MenuIdle, fontSize = 10.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Text(age, color = OverwatchColors.MenuIdle, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun AlertMark(modifier: Modifier) {
    Box(modifier.size(16.dp).background(ALERT_RED, CircleShape).semantics { contentDescription = "Alert" }, Alignment.Center) {
        Text("!", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
