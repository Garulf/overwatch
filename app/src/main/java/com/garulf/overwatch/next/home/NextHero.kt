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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.withTimeoutOrNull

internal const val HERO_TAG = "next-hero"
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
}

internal class HeroActions(val play: (PlexItem) -> Unit, val details: (HeroSlide) -> Unit)

/** What is known about a slide beyond the library list. The text waits for this so a logo never replaces it mid-read. */
private class SlideInfo(val slide: HeroSlide, val detail: PlexDetail?)

@Composable
internal fun NextHero(
    slides: List<HeroSlide>,
    current: HeroSlide,
    shown: Boolean,
    running: Boolean,
    onFinished: () -> Unit,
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
            .offset(x = SAFE_X, y = HERO_TOP)
            .graphicsLayer {
                alpha = presence
                translationY = if (lowEffects) 0f else -HERO_LIFT.toPx() * (1f - presence)
            }
            .testTag(HERO_TAG),
    ) {
        key(current.key) {
            SlideText(current, info?.takeIf { it.slide.key == current.key }, imageLoader)
        }
        Spacer(Modifier.height(16.dp))
        HeroButtons(current, focus, above, below, actions)
        Spacer(Modifier.height(18.dp))
        HeroDots(slides.size, slides.indexOfFirst { it.key == current.key }, rememberSlideTimer(current.key, running, onFinished))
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
        if (info != null) SlideTitle(slide.title, slideLogo(slide, info.detail), imageLoader)
    }
    Column(Modifier.graphicsLayer { alpha = entrance.value }) {
        Spacer(Modifier.height(12.dp))
        SlideFacts(if (info == null) emptyList() else slideFacts(slide, info.detail))
        Spacer(Modifier.height(6.dp))
        SlidePlot(slide.summary.orEmpty())
    }
}

@Composable
private fun SlideTitle(title: String, logo: Any?, imageLoader: ImageLoader) {
    var missing by remember(logo) { mutableStateOf(logo == null) }
    if (missing) {
        BasicText(
            text = title,
            style = NextType.hero.copy(color = LocalNextTokens.current.screen),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        AsyncImage(
            model = logo,
            contentDescription = title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { missing = true },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun SlideFacts(facts: List<String>, modifier: Modifier = Modifier) {
    val style = NextType.meta.copy(color = LocalNextTokens.current.screen)
    Row(modifier.height(15.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        facts.forEach { BasicText(it, style = style, maxLines = 1) }
    }
}

@Composable
private fun SlidePlot(summary: String) {
    val ink = LocalNextTokens.current.screen
    var cut by remember(summary) { mutableStateOf(false) }
    val style = if (cut) {
        NextType.body.copy(brush = Brush.verticalGradient(0.5f to ink, 0.95f to Color.Transparent))
    } else {
        NextType.body.copy(color = ink)
    }
    BasicText(
        text = summary,
        style = style,
        maxLines = 2,
        overflow = TextOverflow.Clip,
        onTextLayout = { cut = it.hasVisualOverflow },
        modifier = Modifier.width(PLOT_WIDTH).height(36.dp),
    )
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
    val playable = slide.item?.takeIf { slide.canPlay }
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NextPill(
            text = if (playable == null) "Details" else slide.playLabel,
            onClick = { if (playable == null) actions.details(slide) else actions.play(playable) },
            modifier = vertical.focusRequester(focus.primary).testTag(HERO_PRIMARY_TAG).focusProperties {
                left = FocusRequester.Cancel
                if (playable == null) right = FocusRequester.Cancel
            },
        )
        if (playable != null) {
            NextPill("Details", { actions.details(slide) }, vertical.focusProperties { right = FocusRequester.Cancel })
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
    Row(Modifier.height(3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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
            .background(LocalNextTokens.current.line)
            .then(fill),
    )
}
