package com.garulf.overwatch.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.OverwatchColors

val LIBRARY_PILLS_TOP = 18.dp
val LIBRARY_GRID_TOP = 18.dp
val LIBRARY_GRID_BOTTOM = 32.dp

private val BackgroundCorner = Color(0xFF060A0E)
private const val BACKGROUND_WIDTH_RADIUS = 1.5542f

private val SectionText = OverwatchColors.Soft
private val SectionLine = OverwatchColors.MenuIcon.copy(alpha = 0.45f)
private val SECTION_LINE_GAP = 7.5.dp

private const val TAB_ENTER_MS = 320
private const val TAB_ENTER_DELAY_MS = 80
private const val TAB_EXIT_MS = 80
private const val TAB_ENTER_SHIFT = 0.4f
private const val TAB_EXIT_SHIFT = 0.1f
private val TabEnterEasing = CubicBezierEasing(0f, 0f, 0.1f, 1f)
private val TabExitEasing = CubicBezierEasing(0.6f, 0f, 1f, 1f)

fun Modifier.libraryBackground(): Modifier = drawWithCache {
    val glow = Brush.radialGradient(listOf(BackgroundCorner, OverwatchColors.Deep), center = Offset.Zero, radius = size.height)
    val stretch = BACKGROUND_WIDTH_RADIUS * size.width / size.height
    val unstretched = Size(size.width / stretch, size.height)
    onDrawBehind {
        scale(scaleX = stretch, scaleY = 1f, pivot = Offset.Zero) { drawRect(glow, size = unstretched) }
    }
}

/**
 * The centred pill row at the top of a library page. Focusing a pill selects its tab; Left on the
 * first pill opens the side menu, when there is one. OK and Down enter [contentFocus].
 */
@Composable
fun <T> LibraryTabs(
    tabs: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onOpenMenu: (() -> Unit)?,
    contentFocus: FocusRequester?,
    modifier: Modifier = Modifier,
    count: (T) -> Int = { 0 },
    pillModifier: (T) -> Modifier = { Modifier },
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_PILLS_TOP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(TAB_PILL_GAP)) {
            tabs.forEachIndexed { index, tab ->
                key(tab) {
                    TabPill(
                        label = label(tab),
                        selected = tab == selected,
                        onFocused = { if (tab != selected) onSelect(tab) },
                        onClick = {
                            if (tab == selected) contentFocus?.requestFocusIfAttached() else onSelect(tab)
                        },
                        count = count(tab),
                        modifier = pillModifier(tab)
                            .focusProperties { down = contentFocus ?: FocusRequester.Cancel }
                            .footerHints(if (contentFocus != null) FooterHint.ok("Browse") else FooterHint.hidden(FooterButton.Ok))
                            .then(if (index == 0) Modifier.onPreviewKeyEvent { consumeLeft(it, onOpenMenu) } else Modifier),
                    )
                }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = end)
    }
}

/**
 * A tab's content that slides in from the side of travel when [state]'s [key] changes, as Steam's
 * tabs do. [order] places a key in the tab order. Low effects swaps instantly. [content] is told
 * whether it is the tab being shown, so the outgoing copy keeps its focus requesters off.
 */
@Composable
fun <S, K> TabContent(
    state: S,
    key: (S) -> K,
    order: (K) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable (state: S, active: Boolean) -> Unit,
) {
    val lowEffects = LocalLowEffects.current
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        contentKey = key,
        transitionSpec = {
            if (lowEffects || key(initialState) == key(targetState)) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                tabTransition(forward = order(key(targetState)) > order(key(initialState)))
            }
        },
        label = "tabContent",
    ) { shown -> content(shown, key(shown) == key(state)) }
}

private fun tabTransition(forward: Boolean): ContentTransform {
    val side = if (forward) 1 else -1
    val enter = slideInHorizontally(tween(TAB_ENTER_MS, TAB_ENTER_DELAY_MS, TabEnterEasing)) { (side * it * TAB_ENTER_SHIFT).toInt() } +
        fadeIn(tween(TAB_ENTER_MS, TAB_ENTER_DELAY_MS, TabEnterEasing))
    val exit = slideOutHorizontally(tween(TAB_EXIT_MS, easing = TabExitEasing)) { (-side * it * TAB_EXIT_SHIFT).toInt() } +
        fadeOut(tween(TAB_EXIT_MS, easing = TabExitEasing))
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text.uppercase(),
            color = SectionText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            maxLines = 1,
        )
        Box(
            Modifier
                .padding(start = SECTION_LINE_GAP)
                .weight(1f)
                .height(0.75.dp)
                .background(Brush.horizontalGradient(listOf(SectionLine, Color.Transparent))),
        )
    }
}

@Composable
fun LibraryNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = OverwatchColors.MenuIdle,
        fontSize = 11.sp,
        maxLines = 2,
        modifier = modifier.fillMaxWidth().padding(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = 6.dp),
        textAlign = TextAlign.Center,
    )
}
