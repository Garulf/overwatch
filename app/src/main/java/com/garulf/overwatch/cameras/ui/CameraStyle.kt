package com.garulf.overwatch.cameras.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.ui.nextFocusRing
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

private val CORNER = 9.dp

@Composable
internal fun Modifier.pictureFrame(focused: Boolean, fill: Color): Modifier =
    if (interfaceStyle() == InterfaceStyle.NEXT) nextFocusRing(focused, CORNER).clip(RoundedCornerShape(CORNER)).background(fill)
    else focusOutline(focused, glow = LocalAccent.current).background(fill)

/** Words that stand on the page and not on a picture. */
@Composable
internal fun pageInk(quiet: Boolean): Color = when {
    interfaceStyle() == InterfaceStyle.NEXT -> LocalNextTokens.current.run { if (quiet) dim else screen }
    quiet -> OverwatchColors.MenuIdle
    else -> OverwatchColors.Text
}
