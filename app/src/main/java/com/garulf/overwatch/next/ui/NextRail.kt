package com.garulf.overwatch.next.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent

internal fun nextRailTag(key: String) = "next-rail-$key"

internal const val RAIL_HOME = "home"

private val PANEL_WIDTH = 220.dp
private val PANEL_SLIDE = 160.dp
private val PILL_X = 8.dp
private val PILL_WIDTH = 204.dp
private val GLYPH_X = 22.dp
private val LABEL_X = 52.dp
private val LABEL_SLIDE = 8.dp
private val ROW_HEIGHT = 30.dp
private val MARK_HEIGHT = 36.dp
private val ROW_SPACING = 2.dp
private const val ROOMY_ROWS = 13
private val RAIL_TOP = 30.dp
private val MARK_GAP = 5.dp
private val DIVIDER_HEIGHT = 12.dp
private val MENU_X = 236.dp
private val MENU_ROW = 36.dp
private val MENU_PADDING = 8.dp
private val MENU_MARGIN = 24.dp
private const val SCRIM = 0.72f

/** A choice in a row's menu. One with [options] of its own opens those in place of the menu. */
internal class RailOption(
    val label: String,
    val checked: Boolean = false,
    val options: List<RailOption> = emptyList(),
    val onChoose: () -> Unit = {},
)

/** One row of the rail. Rows with [options] open them beside themselves; the others run [onClick]. */
internal class RailRow(
    val key: String,
    val glyph: NextGlyph,
    val label: String,
    val value: String? = null,
    val current: Boolean = false,
    val options: List<RailOption> = emptyList(),
    val onClick: () -> Unit = {},
)

/** Where focus is in the rail and which row's options are open. */
internal class NextRailFocus {
    private val requesters = HashMap<String, FocusRequester>()
    var hasFocus by mutableStateOf(false)
    var menu by mutableStateOf<String?>(null)
    var submenu by mutableStateOf<String?>(null)
    var last by mutableStateOf<String?>(null)
    val open get() = hasFocus || menu != null

    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }

    fun request(fallback: String): Boolean =
        last?.let { requester(it).requestFocusIfAttached() } == true || requester(fallback).requestFocusIfAttached()
}

/**
 * The sections and what can be done in this one, down the left edge. It shows only glyphs until it has
 * focus, then widens over the dimmed page.
 */
@Composable
internal fun NextRail(
    sections: List<RailRow>,
    actions: List<RailRow>,
    focus: NextRailFocus,
    enabled: Boolean,
    onHome: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalNextTokens.current
    val open by animateFloatAsState(if (focus.open) 1f else 0f, NextMotion.focus(LocalLowEffects.current), label = "nextRail")
    val menuRow = actions.firstOrNull { it.key == focus.menu }
    BackHandler(enabled = enabled && focus.open && menuRow == null, onBack = onLeave)
    Box(modifier.fillMaxSize()) {
        Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = SCRIM * open }.background(tokens.room))
        Spacer(
            Modifier
                .width(PANEL_WIDTH)
                .fillMaxHeight()
                .graphicsLayer {
                    alpha = open
                    translationX = -PANEL_SLIDE.toPx() * (1f - open)
                }
                .background(tokens.seat, RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)),
        )
        val rows = sections + actions
        val spacing = rowSpacing(rows.size)
        val keys = listOf(RAIL_HOME) + rows.map { it.key }
        val scope = RailScope(focus, enabled, { open }, onLeave, keys)
        Column(
            Modifier
                .padding(top = RAIL_TOP)
                .onFocusChanged { focus.hasFocus = it.hasFocus }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            scope.HomeRow(onHome)
            Spacer(Modifier.height(MARK_GAP - spacing))
            sections.forEach { key(it.key) { scope.Row(it) } }
            Box(Modifier.height(DIVIDER_HEIGHT).padding(start = GLYPH_X), contentAlignment = Alignment.CenterStart) {
                Spacer(Modifier.size(16.dp, 1.dp).background(tokens.line))
            }
            actions.forEach { key(it.key) { scope.Row(it) } }
        }
        if (menuRow != null) RailMenu(menuRow, actionCenter(sections.size, actions.indexOf(menuRow), spacing), focus)
    }
}

@Composable
private fun RailMenu(row: RailRow, center: Dp, focus: NextRailFocus) {
    val limit = launcherScreenSize().height - MENU_MARGIN * 2
    val parent = row.options.firstOrNull { it.label == focus.submenu }
    val options = parent?.options ?: row.options
    val close = {
        focus.submenu = null
        focus.menu = null
        focus.requester(row.key).requestFocusIfAttached()
    }
    key(parent?.label) {
        NextMenu(
            items = options,
            label = { it.label },
            checked = { it.checked },
            onChoose = {
                if (it.options.isNotEmpty()) {
                    focus.submenu = it.label
                } else {
                    close()
                    it.onChoose()
                }
            },
            onDismiss = { if (parent != null) focus.submenu = null else close() },
            modifier = Modifier.offset(MENU_X, menuTop(center, options.size, limit)).heightIn(max = limit),
        )
    }
}

/** Closes the gaps when every section and action together would come too near the foot of the screen. */
private fun rowSpacing(rows: Int): Dp = if (rows > ROOMY_ROWS) 0.dp else ROW_SPACING

private fun actionCenter(sections: Int, index: Int, spacing: Dp): Dp =
    RAIL_TOP + MARK_HEIGHT + MARK_GAP + spacing + (ROW_HEIGHT + spacing) * (sections + index) +
        DIVIDER_HEIGHT + spacing + ROW_HEIGHT / 2

/** Centres a menu on its row, moved as far as it takes to stay on the screen. */
internal fun menuTop(center: Dp, options: Int, limit: Dp): Dp {
    val height = (MENU_ROW * options + MENU_PADDING * 2).coerceAtMost(limit)
    return (center - height / 2).coerceIn(MENU_MARGIN, MENU_MARGIN + limit - height)
}

private class RailScope(
    val focus: NextRailFocus,
    val enabled: Boolean,
    val open: () -> Float,
    val onLeave: () -> Unit,
    val keys: List<String>,
) {
    @Composable
    fun HomeRow(onClick: () -> Unit) {
        Slot(RAIL_HOME, MenuItem.HOME.label, MARK_HEIGHT, held = false, onClick = onClick) { ink, focused ->
            NextMark(Modifier.offset(x = 17.dp), if (focused) ink else LocalAccent.current)
            Label("Overwatch", ink)
        }
    }

    @Composable
    fun Row(row: RailRow) {
        val tokens = LocalNextTokens.current
        val held = focus.menu == row.key
        val description = listOfNotNull(row.label, row.value).joinToString(", ")
        val onClick = { if (row.options.isEmpty()) row.onClick() else focus.menu = row.key }
        Slot(row.key, description, ROW_HEIGHT, held, onClick) { ink, focused ->
            val glyphInk = when {
                focused -> ink
                row.current || held -> tokens.screen
                else -> tokens.dim
            }
            NextIcon(row.glyph, glyphInk, Modifier.offset(x = GLYPH_X), filled = row.current && !focused)
            Label(row.label, ink)
            if (row.value != null) {
                BasicText(
                    row.value,
                    style = NextType.body.copy(color = if (focused) ink else tokens.dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).widthIn(max = 92.dp).revealed(),
                )
            }
        }
    }

    @Composable
    private fun Label(text: String, ink: Color) {
        BasicText(text, style = NextType.action.copy(color = ink), maxLines = 1, modifier = Modifier.offset(x = LABEL_X).revealed())
    }

    private fun Modifier.revealed() = graphicsLayer {
        alpha = open()
        translationX = -LABEL_SLIDE.toPx() * (1f - open())
    }

    @Composable
    private fun Slot(
        name: String,
        description: String,
        height: Dp,
        held: Boolean,
        onClick: () -> Unit,
        content: @Composable BoxScope.(ink: Color, focused: Boolean) -> Unit,
    ) {
        val tokens = LocalNextTokens.current
        var focused by remember { mutableStateOf(false) }
        val index = keys.indexOf(name)
        val fill = when {
            focused -> LocalAccent.current
            held -> tokens.line
            else -> Color.Transparent
        }
        Box(
            Modifier
                .testTag(nextRailTag(name))
                .size(PANEL_WIDTH, height)
                .focusRequester(focus.requester(name))
                .focusProperties {
                    canFocus = enabled
                    left = FocusRequester.Cancel
                    up = keys.getOrNull(index - 1)?.let(focus::requester) ?: FocusRequester.Cancel
                    down = keys.getOrNull(index + 1)?.let(focus::requester) ?: FocusRequester.Cancel
                }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) focus.last = name
                }
                .onKeyEvent { event ->
                    (event.key == Key.DirectionRight).also { if (it && event.type == KeyEventType.KeyDown) onLeave() }
                }
                .semantics { contentDescription = description }
                .clickable(interactionSource = null, indication = null, onClick = onClick),
            contentAlignment = Alignment.CenterStart,
        ) {
            Spacer(Modifier.offset(x = PILL_X).size(PILL_WIDTH, height).background(fill, CircleShape))
            content(if (focused) tokens.room else tokens.screen, focused)
        }
    }
}
