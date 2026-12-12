package com.garulf.overwatch.power

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamMenuEasing

const val SLEEP_SETUP_MESSAGE = "Sleep needs a one-time setup over ADB."

private val RowMinWidth = 210.dp
private val RowHeight = 36.dp
private val RowGap = 1.5.dp
private const val LIST_FADE_MS = 500
private val ListShadow = RectShadow(Color.Black.copy(alpha = 0.5f), blurRadius = 6.dp)

@Composable
fun PowerMenu(controller: PowerController, onClose: () -> Unit) {
    val firstButton = remember { FocusRequester() }
    var setupNeeded by remember { mutableStateOf(false) }
    val skipFade = LocalLowEffects.current
    val listAlpha = remember { Animatable(if (skipFade) 1f else 0f) }
    LaunchedEffect(Unit) { firstButton.requestFocusIfAttached() }
    LaunchedEffect(Unit) { listAlpha.animateTo(1f, tween(LIST_FADE_MS, easing = SteamMenuEasing)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Power",
                color = OverwatchColors.MenuLabel,
                fontSize = 13.5.sp,
                lineHeight = 16.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 7.5.dp, start = 15.dp, end = 15.dp),
            )
            if (setupNeeded) {
                Text(
                    SLEEP_SETUP_MESSAGE,
                    color = OverwatchColors.Muted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(7.5.dp))
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = listAlpha.value
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .padding(top = 11.25.dp, bottom = 30.dp)
                    .widthIn(min = RowMinWidth)
                    .width(IntrinsicSize.Max)
                    .rectShadow(ListShadow),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                PowerRow(
                    "Sleep",
                    onClick = {
                        when (controller.sleep()) {
                            SleepResult.Locked -> onClose()
                            SleepResult.NeedsSetup -> setupNeeded = true
                        }
                    },
                    modifier = Modifier.focusRequester(firstButton),
                )
                PowerRow("Cancel", onClose)
            }
        }
    }
}

@Composable
private fun PowerRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(RowHeight)
            .background(if (focused) Color.White else OverwatchColors.MenuRaised)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 10.5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, color = if (focused) OverwatchColors.Deep else OverwatchColors.MenuIdle, fontSize = 12.sp)
    }
}
