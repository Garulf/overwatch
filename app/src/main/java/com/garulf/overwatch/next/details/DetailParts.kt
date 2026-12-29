package com.garulf.overwatch.next.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.library.watchState
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.mediaFacts
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.play.finishTime
import com.garulf.overwatch.ui.LocalLowEffects
import kotlinx.coroutines.delay

internal const val DETAIL_PANEL_TAG = "next-detail-panel"

internal fun nextPillTag(key: String) = "next-pill-$key"

internal val HEADER_TOP = 19.dp
internal val PANEL_TOP = 74.5.dp
private val HEADER_HEIGHT = 258.dp
private val TITLE_WIDTH = 500.dp
private val LOGO_WIDTH = 350.dp
private val LOGO_HEIGHT = 100.dp
private val PLOT_WIDTH = 390.dp
private val PANEL_WIDTH = 298.dp
private const val LOGO_WAIT_MS = 1_500L

/** The title and what there is to know about it, standing on the pills below. */
@Composable
internal fun DetailHeader(content: DetailContent, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    Column(modifier.height(HEADER_HEIGHT), verticalArrangement = Arrangement.Bottom) {
        SettledTitle(content, imageLoader)
        if (content.subtitle != null) {
            BasicText(
                content.subtitle,
                style = NextType.item.copy(color = LocalNextTokens.current.screen),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).width(TITLE_WIDTH),
            )
        }
        FactsRow(
            facts = content.facts,
            modifier = Modifier.padding(top = 10.dp),
            asides = listOfNotNull(watchState(content.item)?.label, content.playsFrom?.let { endsAt(content.item, it) }),
        )
        content.item.summary?.takeIf { it.isNotBlank() }?.let {
            PlotText(it, maxLines = 4, fadeFrom = 0.6f, modifier = Modifier.padding(top = 10.dp).width(PLOT_WIDTH))
        }
        if (content.genres.isNotEmpty()) {
            BasicText(
                content.genres.joinToString(" / "),
                style = NextType.meta.copy(color = LocalNextTokens.current.dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp).width(TITLE_WIDTH),
            )
        }
    }
}

@Composable
private fun endsAt(item: PlexItem, from: Long): String? = finishTime(item.durationMs, from)?.let { "Ends at $it" }

/** Waits a moment for the logo, so it never replaces a title that is already being read. */
@Composable
private fun SettledTitle(content: DetailContent, imageLoader: ImageLoader) {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOGO_WAIT_MS)
        waited = true
    }
    val settled = content.settled || waited
    val shown by animateFloatAsState(if (settled) 1f else 0f, NextMotion.focus(LocalLowEffects.current), label = "detailTitle")
    val logo = content.logo?.let { PlexArt(it, PlexArtSizes.LOGO) }
    Box(Modifier.graphicsLayer { alpha = shown }, contentAlignment = Alignment.BottomStart) {
        val space = if (logo == null) Modifier.width(TITLE_WIDTH) else Modifier.size(LOGO_WIDTH, LOGO_HEIGHT)
        LogoTitle(content.title, logo, NextType.hero, imageLoader, space)
    }
}

@Composable
internal fun DetailPills(
    pills: List<DetailAction>,
    lit: Set<String>,
    requesters: MutableMap<String, FocusRequester>,
    below: () -> FocusRequester?,
    onPress: (DetailAction) -> Unit,
    onFocused: (String) -> Unit,
    onPlaced: (String, Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pills.forEachIndexed { index, pill ->
            key(pill.key) {
                val requester = remember { FocusRequester() }
                DisposableEffect(pill.key) {
                    requesters[pill.key] = requester
                    onDispose { requesters.remove(pill.key, requester) }
                }
                NextPill(
                    text = pill.label,
                    onClick = { onPress(pill) },
                    lit = pill.key in lit,
                    modifier = Modifier
                        .testTag(nextPillTag(pill.key))
                        .onGloballyPositioned { onPlaced(pill.key, it.boundsInRoot()) }
                        .focusRequester(requester)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = below() ?: FocusRequester.Cancel
                            if (index == 0) left = FocusRequester.Cancel
                            if (index == pills.lastIndex) right = FocusRequester.Cancel
                        }
                        .onFocusChanged { if (it.isFocused) onFocused(pill.key) },
                )
            }
        }
    }
}

@Composable
internal fun DetailPanelView(panel: DetailPanel, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    Column(
        modifier
            .testTag(DETAIL_PANEL_TAG)
            .width(PANEL_WIDTH)
            .background(tokens.seat, RoundedCornerShape(14.dp))
            .padding(20.dp),
    ) {
        BasicText(panel.title, style = NextType.row.copy(color = tokens.screen))
        panel.groups.forEach { (name, value) ->
            BasicText(name, style = NextType.meta.copy(color = tokens.dim), modifier = Modifier.padding(top = 12.dp))
            BasicText(
                value,
                style = NextType.action.copy(color = tokens.screen),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
internal fun EpisodeInfo(item: PlexItem, modifier: Modifier = Modifier) {
    if (item.kind != PlexKind.EPISODE) return
    Column(modifier.width(PLOT_WIDTH)) {
        FactsRow(mediaFacts(item, null), asides = listOfNotNull(watchState(item)?.label))
        PlotText(
            item.displayItem().summary.orEmpty(),
            maxLines = 6,
            fadeFrom = 0.7f,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}
