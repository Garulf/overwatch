package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextDark
import com.garulf.overwatch.next.theme.NextLight
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle

internal val LocalDisplay = staticCompositionLocalOf { DisplaySettings() }

/** [light] turns Next's pages light. The other interface has one look and never passes it. */
@Composable
fun LauncherDisplay(settings: DisplaySettings, light: Boolean = false, content: @Composable () -> Unit) {
    val system = LocalDensity.current
    val density = system.density * settings.uiFactor * settings.screenFraction
    CompositionLocalProvider(
        LocalDisplay provides settings,
        LocalNextTokens provides if (light) NextLight else NextDark,
        LocalDensity provides Density(density, system.fontScale),
    ) {
        val background = if (settings.screenFraction < 1f) Modifier.background(Color.Black) else Modifier
        ScreenArea(background, content)
    }
}

@Composable
private fun ScreenArea(modifier: Modifier, content: @Composable () -> Unit) {
    val fraction = LocalDisplay.current.screenFraction
    val area = Modifier.fillMaxSize(fraction)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(if (fraction < 1f) area.clipToBounds() else area, propagateMinConstraints = true) { content() }
    }
}

/** Dresses a window that keeps the system's own scale, such as the video player. */
@Composable
internal fun WithInterfaceStyle(style: InterfaceStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDisplay provides DisplaySettings(interfaceStyle = style), content = content)
}

@Composable
internal fun interfaceStyle(): InterfaceStyle = LocalDisplay.current.interfaceStyle

@Composable
internal fun launcherScreenSize(): DpSize {
    val config = LocalConfiguration.current
    val scale = LocalDisplay.current.uiFactor
    return DpSize(config.screenWidthDp.dp / scale, config.screenHeightDp.dp / scale)
}

@Composable
internal fun LauncherDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Dialog(onDismissRequest, properties) {
        CompositionLocalProvider(LocalDensity provides density) {
            if (properties.usePlatformDefaultWidth) content() else ScreenArea(Modifier, content)
        }
    }
}
