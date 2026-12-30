package com.garulf.overwatch.next.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextMenu
import com.garulf.overwatch.next.ui.NextRows
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.rememberNextRowsFocus
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val FOCUS_ATTEMPTS = 20
private const val MENU_FADE_MS = 200
private const val LOADING_DELAY_MS = 600L
private val HEADER_LIFT = 210.dp
private val PILLS_Y = 293.dp
private val PILLS_CENTRE = PILLS_Y + 18.dp
private val PANEL_BOTTOM = PILLS_Y - 12.dp
private val ROWS_Y = 356.dp
private val EPISODE_INFO_Y = 300.dp
private val MENU_WIDTH = 280.dp
private val MENU_GAP = 8.dp
private val MENU_MARGIN = 24.dp

private enum class DetailZone { PILLS, ROWS }

/** While [waiting], a page that was left from a row holds out for its card instead of settling for a pill. */
private class ReturnToRow(var waiting: Boolean)

@Composable
internal fun DetailScreen(
    content: DetailContent?,
    message: String?,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    NextScreen {
        Box(Modifier.fillMaxSize()) {
            if (content == null) {
                LitStage(art = { null }, hero = false, loader = sceneLoader, lowEffects = LocalLowEffects.current)
                Notice(message)
            } else {
                DetailBody(content, imageLoader, sceneLoader, onOpenPage)
                MessageBar(message, Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

@Composable
private fun BoxScope.Notice(message: String?) {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        waited = true
    }
    val text = message ?: if (waited) "Loading…" else return
    BasicText(text, style = NextType.item.copy(color = LocalNextTokens.current.dim), modifier = Modifier.align(Alignment.Center))
}

@Composable
private fun DetailBody(
    content: DetailContent,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val lowEffects = LocalLowEffects.current
    val rows = content.rows
    val pills = content.allPills()
    val rowsFocus = rememberNextRowsFocus()
    val pillFocus = remember { HashMap<String, FocusRequester>() }
    val menuFocus = remember { FocusRequester() }
    var zone by rememberSaveable { mutableStateOf(DetailZone.PILLS) }
    var lastPill by rememberSaveable { mutableStateOf(PLAY_KEY) }
    var menu by remember { mutableStateOf<String?>(null) }
    var panelOpen by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    if (content.ready) ready = true
    val returning = remember { ReturnToRow(waiting = true) }

    fun pillDestination(): FocusRequester? = pillFocus[lastPill] ?: pills.firstOrNull()?.let { pillFocus[it.key] }

    fun rowDestination(): FocusRequester? = rowsFocus.destination(rows.getOrNull(rowsFocus.rowIndex(rows)))

    fun focusPage(): Boolean {
        if (!ready) return false
        if (menu != null) return menuFocus.requestFocusIfAttached()
        val inRows = zone == DetailZone.ROWS && rows.isNotEmpty()
        if (inRows && returning.waiting) return rowDestination()?.requestFocusIfAttached() == true
        val targets = if (inRows) listOf(rowDestination(), pillDestination()) else listOf(pillDestination(), rowDestination())
        return targets.any { it?.requestFocusIfAttached() == true }
    }

    fun closeMenu() {
        lastPill = MORE_KEY
        pillDestination()?.requestFocusIfAttached()
        menu = null
    }

    fun backToPills() {
        rows.firstOrNull()?.let { rowsFocus.moveTo(it.key) }
        zone = DetailZone.PILLS
        focusPage()
    }

    LaunchedEffect(ready, pills.map { it.key }, rows.map { it.key }) {
        if (!ready) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (hasFocus || focusPage()) {
                returning.waiting = false
                return@LaunchedEffect
            }
        }
        returning.waiting = false
        focusPage()
    }
    LaunchedEffect(content.startCards, rows) {
        if (zone == DetailZone.ROWS) return@LaunchedEffect
        rows.forEach { row -> content.startCards[row.key]?.let { rowsFocus.startAt(row, it) } }
    }
    val pickerOpen = LocalProfilePickerOpen.current
    LaunchedEffect(pickerOpen) { if (pickerOpen) menu = null }

    BackHandler(enabled = zone == DetailZone.ROWS && pills.isNotEmpty()) { backToPills() }
    BackHandler(enabled = panelOpen && zone == DetailZone.PILLS) { panelOpen = false }

    val focusedRow = rowsFocus.rowIndex(rows)
    val away = zone == DetailZone.ROWS && rows.isNotEmpty() && !(focusedRow == 0 && rows.firstOrNull()?.shape == NextShape.PERSON)
    val presence by animateFloatAsState(if (away) 0f else 1f, NextMotion.handoff(lowEffects), label = "detailHeader")
    val clear by animateFloatAsState(if (menu == null) 1f else 0f, tween(if (lowEffects) 0 else MENU_FADE_MS), label = "detailMenu")
    val leaving = Modifier.graphicsLayer {
        alpha = presence
        translationY = if (lowEffects) 0f else -HEADER_LIFT.toPx() * (1f - presence)
    }
    val fading = Modifier.graphicsLayer { alpha = clear }
    var pageX by remember { mutableFloatStateOf(0f) }
    var moreBounds by remember { mutableStateOf(Rect.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { pageX = it.positionInRoot().x }
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusProperties { onEnter = { if (!focusPage()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        LitStage(
            art = { content.scene },
            hero = !away,
            loader = sceneLoader,
            lowEffects = lowEffects,
        )
        if (content.scene != null) DetailShade()
        if (rows.isNotEmpty()) {
            if (away) {
                BasicText(
                    content.title,
                    style = NextType.title.copy(color = LocalNextTokens.current.screen),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = SAFE_X, vertical = 38.dp).graphicsLayer { alpha = 1f - presence },
                )
            }
            NextRows(
                rows = rows,
                focus = rowsFocus,
                restingY = ROWS_Y.takeUnless { away },
                up = ::pillDestination,
                modifier = fading.onFocusChanged { if (it.hasFocus) zone = DetailZone.ROWS },
            ) { card, shape, focused, modifier ->
                NextDetailCard(card, shape, focused, onOpenPage, imageLoader, modifier)
            }
            FocusedEpisode(shown = away && focusedRow == rows.lastIndex, entry = { rowsFocus.entry(rows) })
        }
        Box(leaving.fillMaxSize()) {
            if (presence > 0f) DetailHeader(content, imageLoader, fading.offset(x = SAFE_X, y = HEADER_TOP))
            if (panelOpen && content.panel != null) {
                Box(
                    fading.fillMaxWidth().height(PANEL_BOTTOM).padding(end = SAFE_X),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    DetailPanelView(content.panel)
                }
            }
            DetailPills(
                pills = pills,
                lit = setOfNotNull(MORE_KEY.takeIf { menu != null }, PANEL_KEY.takeIf { panelOpen }),
                requesters = pillFocus,
                below = { rowsFocus.destination(rows.firstOrNull()) },
                onPress = { pill ->
                    when (pill.key) {
                        MORE_KEY -> {
                            panelOpen = false
                            menu = MORE_KEY
                        }
                        PANEL_KEY -> panelOpen = !panelOpen
                        else -> pill.run()
                    }
                },
                onFocused = {
                    if (menu == null) {
                        lastPill = it
                        zone = DetailZone.PILLS
                    }
                },
                onPlaced = { key, bounds -> if (key == MORE_KEY) moreBounds = bounds },
                modifier = Modifier.offset(x = SAFE_X, y = PILLS_Y),
            )
        }
        menu?.let { open ->
            val choices = content.more.firstOrNull { it.key == open }?.choices
            NextMenu(
                items = choices ?: content.more,
                label = { it.label },
                onChoose = { action ->
                    if (action.choices.isNotEmpty()) {
                        menu = action.key
                    } else {
                        closeMenu()
                        action.run()
                    }
                },
                onDismiss = { if (choices == null) closeMenu() else menu = MORE_KEY },
                modifier = Modifier.besidePill(moreBounds.translate(-pageX, 0f)).focusRequester(menuFocus),
                checked = { it.checked },
                value = { it.value },
                width = MENU_WIDTH,
                page = open,
            )
        }
    }
}

@Composable
private fun DetailShade() {
    val tokens = LocalNextTokens.current
    val wash = tokens.room.copy(alpha = if (tokens.light) 0.85f else 0.70f)
    val clear = wash.copy(alpha = 0f)
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val text = Brush.horizontalGradient(0.52f to wash.copy(alpha = wash.alpha * 0.65f), 0.73f to clear)
            val rows = Brush.verticalGradient(0.59f to clear, 0.72f to wash.copy(alpha = wash.alpha * 0.35f), 0.87f to wash)
            onDrawBehind {
                drawRect(text)
                drawRect(rows)
            }
        },
    )
}

private fun DetailContent.allPills(): List<DetailAction> = pills + listOfNotNull(
    panel?.let { DetailAction(PANEL_KEY, it.title) },
    DetailAction(MORE_KEY, "More").takeIf { more.isNotEmpty() },
)

/** To the right of the pill, or to its left when there is no room, level with the row of pills. */
private fun Modifier.besidePill(pill: Rect): Modifier = layout { measurable, constraints ->
    val gap = MENU_GAP.roundToPx()
    val margin = MENU_MARGIN.roundToPx()
    val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = constraints.maxHeight - 2 * margin))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val right = pill.right.roundToInt() + gap
        val fits = right + menu.width <= constraints.maxWidth - margin
        val x = if (fits) right else pill.left.roundToInt() - gap - menu.width
        val y = PILLS_CENTRE.roundToPx() - menu.height / 2
        menu.place(x, y.coerceIn(margin, constraints.maxHeight - margin - menu.height))
    }
}

/** What the focused episode is about, under the last row while the page's own text is out of the way. */
@Composable
private fun FocusedEpisode(shown: Boolean, entry: () -> DetailCard?) {
    if (!shown) return
    (entry() as? DetailCard.Title)?.let { EpisodeInfo(it.item, Modifier.offset(x = SAFE_X, y = EPISODE_INFO_Y)) }
}
