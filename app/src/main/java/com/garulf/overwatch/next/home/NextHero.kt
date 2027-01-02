package com.garulf.overwatch.next.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.withTimeoutOrNull

internal const val HERO_TAG = "next-hero"
internal const val HERO_DOTS_TAG = "next-hero-dots"
internal const val HERO_PRIMARY_TAG = "next-hero-primary"

private val HERO_TOP = 98.dp
private val HERO_LIFT = 210.dp
private val LOGO_WIDTH = 300.dp
private val LOGO_HEIGHT = 110.dp
private val PLOT_WIDTH = 350.dp
private val LOGO_SLIDE = 20.dp
private const val DETAIL_WAIT_MS = 1_500L

internal class HeroFocus {
    val primary = FocusRequester()
    val featured = FocusRequester()
}

internal class HeroActions(val play: (HeroSlide) -> Unit, val details: (HeroSlide) -> Unit)

/** What is known about a slide beyond the library list. The text waits for this so a logo never replaces it mid-read. */
private class SlideInfo(val slide: HeroSlide, val detail: PlexDetail?)

@Composable
internal fun NextHero(
    slides: List<HeroSlide>,
    current: HeroSlide,
    shown: Boolean,
    running: Boolean,
    onFinished: () -> Unit,
    restingY: Dp,
    onSelect: ((HeroSlide) -> Unit)?,
    loadDetail: suspend (PlexItem) -> PlexDetail?,
    focus: HeroFocus,
    above: () -> FocusRequester?,
    below: () -> FocusRequester?,
    actions: HeroActions,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val lowEffects = LocalLowEffects.current
    val presence by animateFloatAsState(if (shown) 1f else 0f, NextMotion.handoff(lowEffects), label = "nextHero")
    val info by produceState<SlideInfo?>(null, current.key) {
        val detail = current.item?.let { withTimeoutOrNull(DETAIL_WAIT_MS) { loadDetail(it) } }
        value = SlideInfo(current, detail)
    }
    Column(
        modifier
            .offset(y = HERO_TOP)
            .graphicsLayer {
                alpha = presence
                translationY = if (lowEffects) 0f else -HERO_LIFT.toPx() * (1f - presence)
            }
            .testTag(HERO_TAG)
            .focusGroup(),
    ) {
        val index = slides.indexOfFirst { it.key == current.key }
        var browsing by remember(onSelect != null) { mutableStateOf(false) }
        val progress = rememberSlideTimer(current.key, running && slides.size > 1 && !browsing, onFinished)
        val header = if (onSelect != null) Modifier.height(restingY - HERO_TOP) else Modifier
        Column(header.padding(start = SAFE_X)) {
            key(current.key) {
                SlideText(current, info?.takeIf { it.slide.key == current.key }, imageLoader)
            }
            Spacer(Modifier.height(16.dp))
            HeroButtons(current, focus, above, { if (onSelect != null) focus.featured else below() }, actions)
            if (onSelect == null) {
                Spacer(Modifier.height(18.dp))
                HeroDots(slides.size, index, progress)
            }
        }
        if (onSelect != null) {
            FeaturedRow(
                slides = slides,
                index = index,
                imageLoader = imageLoader,
                onSelect = {
                    browsing = true
                    onSelect(it)
                },
                onLeave = { browsing = false },
                onOpen = { if (current.live != null) actions.play(current) else actions.details(current) },
                modifier = Modifier.focusRequester(focus.featured).focusProperties {
                    up = focus.primary
                    down = below() ?: FocusRequester.Cancel
                },
            )
        }
    }
}

@Composable
private fun SlideText(slide: HeroSlide, info: SlideInfo?, imageLoader: ImageLoader) {
    val lowEffects = LocalLowEffects.current
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(info != null) {
        if (info == null) return@LaunchedEffect
        val duration = if (lowEffects) 0 else NextMotion.LOGO_MS
        entrance.animateTo(1f, tween(duration, delayMillis = if (lowEffects) 0 else NextMotion.LOGO_DELAY_MS, easing = NextMotion.cubicOut))
    }
    Box(
        Modifier.size(LOGO_WIDTH, LOGO_HEIGHT).graphicsLayer {
            alpha = entrance.value
            translationX = if (lowEffects) 0f else -LOGO_SLIDE.toPx() * (1f - entrance.value)
        },
        contentAlignment = Alignment.BottomStart,
    ) {
        if (info != null) LogoTitle(slide.title, slideLogo(slide, info.detail), NextType.hero, imageLoader)
    }
    Column(Modifier.graphicsLayer { alpha = entrance.value }) {
        Spacer(Modifier.height(12.dp))
        FactsRow(if (info == null) emptyList() else slideFacts(slide, info.detail))
        Spacer(Modifier.height(6.dp))
        PlotText(slide.summary.orEmpty(), maxLines = 2, fadeFrom = 0.5f, modifier = Modifier.width(PLOT_WIDTH).height(36.dp))
    }
}

@Composable
private fun HeroButtons(
    slide: HeroSlide,
    focus: HeroFocus,
    above: () -> FocusRequester?,
    below: () -> FocusRequester?,
    actions: HeroActions,
) {
    val vertical = Modifier.focusProperties {
        up = above() ?: FocusRequester.Cancel
        down = below() ?: FocusRequester.Cancel
    }
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NextPill(
            text = if (slide.canPlay) slide.playLabel else slide.openLabel,
            onClick = { if (slide.canPlay) actions.play(slide) else actions.details(slide) },
            modifier = vertical.focusRequester(focus.primary).testTag(HERO_PRIMARY_TAG).focusProperties {
                left = FocusRequester.Cancel
                if (!slide.canPlay) right = FocusRequester.Cancel
            },
        )
        if (slide.canPlay) {
            NextPill(slide.detailsLabel, { actions.details(slide) }, vertical.focusProperties { right = FocusRequester.Cancel })
        }
    }
}

/** Counts a slide's time on screen from 0 to 1 and then calls [onFinished]. */
@Composable
private fun rememberSlideTimer(slide: String, running: Boolean, onFinished: () -> Unit): FloatState {
    val progress = remember(slide) { mutableFloatStateOf(0f) }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(slide, running) {
        progress.floatValue = 0f
        if (!running) return@LaunchedEffect
        val start = withInfiniteAnimationFrameMillis { it }
        while (progress.floatValue < 1f) {
            withInfiniteAnimationFrameMillis { now ->
                progress.floatValue = ((now - start).toFloat() / NextMotion.SLIDE_HOLD_MS).coerceAtMost(1f)
            }
        }
        finish()
    }
    return progress
}

@Composable
private fun HeroDots(count: Int, current: Int, progress: FloatState) {
    Row(Modifier.height(3.dp).testTag(HERO_DOTS_TAG), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (count < 2) return@Row
        repeat(count) { index -> HeroDot(progress.takeIf { index == current }) }
    }
}

@Composable
private fun HeroDot(progress: FloatState?) {
    val accent = LocalAccent.current
    val fill = if (progress == null) {
        Modifier
    } else {
        Modifier.drawBehind {
            drawRoundRect(accent, size = Size(size.width * progress.floatValue, size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
    Spacer(
        Modifier
            .size(if (progress == null) 8.dp else 32.dp, 3.dp)
            .clip(CircleShape)
            .background(LocalNextTokens.current.track)
            .then(fill),
    )
}
