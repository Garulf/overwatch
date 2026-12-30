package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ambient.AmbientRows
import com.garulf.overwatch.next.settings.NextSlider
import com.garulf.overwatch.next.settings.nextRowFocus
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.SettingsToggle
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.toggleSound
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val INTERFACE_STYLE_TITLE = "Interface Style"
internal const val COLOR_MODE_TITLE = "Color Mode"
internal const val FEATURED_ROW_TITLE = "Featured row"
internal const val FEATURED_ROW_SUBTITLE = "Replace the slideshow timer on Next Home with a row of thumbnails. Press Left or Right to choose a slide and pause rotation."

@Composable
internal fun DisplayPane(display: DisplaySettings, actions: SettingsActions, lowEffects: Boolean, deviceUnlocked: Boolean) {
    Column(Modifier.padding(horizontal = paneSidePadding())) {
        SectionHeader("Interface", first = true)
        MainUserRow(INTERFACE_STYLE_TITLE) {
            ValueRow(
                title = INTERFACE_STYLE_TITLE,
                options = InterfaceStyle.entries,
                current = display.interfaceStyle,
                label = { it.label },
                onPick = actions.setInterfaceStyle,
            )
        }
        if (display.interfaceStyle == InterfaceStyle.NEXT) {
            MainUserRow(COLOR_MODE_TITLE) {
                ValueRow(
                    title = COLOR_MODE_TITLE,
                    options = ColorMode.entries,
                    current = display.colorMode,
                    label = { it.label },
                    onPick = actions.setColorMode,
                    subtitle = "Light by Day is light from sunrise to sunset at your weather location.",
                )
            }
            MainUserRow(FEATURED_ROW_TITLE) {
                ToggleRow(
                    title = FEATURED_ROW_TITLE,
                    subtitle = FEATURED_ROW_SUBTITLE,
                    on = display.featuredRow,
                    onToggle = actions.setFeaturedRow,
                )
            }
        }
        SectionHeader("Display scaling")
    }
    LocalView.current.display?.mode?.let { mode ->
        Resolution("${mode.physicalWidth}×${mode.physicalHeight}@${mode.refreshRate.roundToInt()}")
        Divider()
    }
    MainUserRow("Automatically Scale User Interface") {
        AutomaticScale("Automatically Scale User Interface", display.autoUiScale, actions.setAutoUiScale)
        if (!display.autoUiScale) {
            ScaleSlider("UI Scale", "MORE CONTENT", "LARGER TEXT", DisplaySettings.uiScales, display.uiScale, actions.setUiScale)
        }
    }
    Divider()
    MainUserRow("Automatically Scale Image") {
        AutomaticScale("Automatically Scale Image", display.autoScreenSize, actions.setAutoScreenSize)
        if (!display.autoScreenSize) {
            ScaleSlider("Image Scale", "SMALLER", "LARGER", DisplaySettings.screenSizes, display.screenSize, actions.setScreenSize)
        }
    }
    Divider()
    Column(Modifier.padding(horizontal = paneSidePadding())) {
        AmbientRows(actions, lowEffects, deviceUnlocked)
    }
    StatusBarPane(actions)
}

@Composable
private fun Resolution(value: String) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return InfoRow("Resolution", value = value)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = paneSidePadding(), vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Resolution", color = OverwatchColors.MenuLabel, fontSize = 12.sp)
        Text(value, color = OverwatchColors.MenuIdle, fontSize = 12.sp)
    }
}

@Composable
private fun Divider() {
    if (interfaceStyle() == InterfaceStyle.NEXT) return
    Spacer(Modifier.fillMaxWidth().padding(horizontal = paneSidePadding()).height(0.75.dp).background(Color.White.copy(alpha = 0.08f)))
}

@Composable
private fun AutomaticScale(title: String, on: Boolean, onToggle: (Boolean) -> Unit) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return ToggleRow(title, on = on, onToggle = onToggle)
    val sounds = LocalUiSounds.current
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.settingAnchor(title).fillMaxWidth().height(31.5.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) OverwatchColors.Segment else Color.Transparent)
            .toggleable(on, role = Role.Switch) {
                sounds.play(toggleSound(it))
                onToggle(it)
            }
            .padding(horizontal = paneSidePadding()),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = if (focused) Color.White else OverwatchColors.MenuLabel, fontSize = 12.sp)
        SettingsToggle(on, focused)
    }
}

@Composable
internal fun ScaleSlider(
    title: String,
    left: String,
    right: String,
    options: List<Int>,
    value: Int,
    onChange: (Int) -> Unit,
    reset: Int = 100,
) {
    val index = options.indexOf(value)
    val sounds = LocalUiSounds.current
    var focused by remember { mutableStateOf(false) }
    fun select(next: Int): Boolean {
        if (next == value) return false
        onChange(next)
        return true
    }
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val adjust =
        Modifier.settingAnchor(title)
            .onFocusChanged { focused = it.isFocused }
            .footerHints(FooterHint.ok("Reset"))
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    val moved = select(options.getOrNull(index + step) ?: value)
                    sounds.navigated(moved, event.nativeKeyEvent.repeatCount > 0, event.nativeKeyEvent.eventTime)
                }
                true
            }
            .semantics {
                contentDescription = title
                stateDescription = "$value%"
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), options.first().toFloat()..options.last().toFloat(), options.size - 2)
                setProgress { target -> select(options.minBy { abs(it - target) }) }
            }
            .clickable(null, if (next) null else LocalIndication.current, onClickLabel = "Reset") { select(reset) }
    if (next) {
        return NextSlider(
            title = title,
            value = "$value%",
            hint = "OK for $reset%",
            fraction = index / options.lastIndex.toFloat(),
            reset = options.indexOf(reset) / options.lastIndex.toFloat(),
            focused = focused,
            modifier = adjust.nextRowFocus(focused),
        )
    }
    Column(
        adjust
            .fillMaxWidth()
            .background(if (focused) OverwatchColors.Segment else Color.Transparent)
            .padding(horizontal = paneSidePadding(), vertical = 6.dp),
    ) {
        val accent = LocalAccent.current
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val radius = 9.dp.toPx()
            fun position(i: Int) = radius + (size.width - 2 * radius) * i / options.lastIndex
            val y = size.height - radius
            val thumb = Offset(position(index), y)
            val start = Offset(2.25.dp.toPx(), y)
            drawLine(Color.White.copy(alpha = 0.1f), start, Offset(size.width - start.x, y), 4.5.dp.toPx(), StrokeCap.Round)
            drawLine(accent, start, thumb, 4.5.dp.toPx(), StrokeCap.Round)
            val marker = position(options.indexOf(reset))
            drawPath(Path().apply {
                moveTo(marker - 4.5.dp.toPx(), 0f)
                lineTo(marker + 4.5.dp.toPx(), 0f)
                lineTo(marker, 4.5.dp.toPx())
                close()
            }, OverwatchColors.Muted)
            if (focused) drawCircle(accent.copy(alpha = 0.4f), radius + 2.dp.toPx(), thumb)
            drawCircle(Color.White, radius, thumb)
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(left, color = OverwatchColors.MenuLabel, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Text(right, color = OverwatchColors.MenuLabel, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        }
    }
}
