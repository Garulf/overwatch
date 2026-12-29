package com.garulf.overwatch.next.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.mediaFacts
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val SETTLE_MS = 300L
private const val DETAIL_WAIT_MS = 1_500L
private const val PLOT_LINES = 10
private const val PLOT_FADE = 0.85f
private val TITLE_HEIGHT = 66.dp
private val LOGO_WIDTH = 200.dp
private val PANEL_WIDTH = 258.dp

/** Looks up what a library list leaves out. [known] answers at once for a title seen before. */
internal class DetailSource(val known: (PlexItem) -> PlexDetail?, val load: suspend (PlexItem) -> PlexDetail?)

private class TitleDetail(val detail: PlexDetail?)

/** Everything about the focused card, beside the titles. */
@Composable
internal fun LibraryInfo(entry: LibraryEntry, details: DetailSource, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    Column(modifier.width(PANEL_WIDTH)) {
        key(entry.key) {
            when (entry) {
                is LibraryEntry.Title -> TitleInfo(entry, details, imageLoader)
                is LibraryEntry.Group -> PlainInfo(entry.title, listOfNotNull(entry.subtitle, entry.collection.section), plot = "", imageLoader)
                is LibraryEntry.Channel -> PlainInfo(entry.title, emptyList(), entry.subtitle.orEmpty(), imageLoader)
            }
        }
    }
}

@Composable
private fun TitleInfo(entry: LibraryEntry.Title, details: DetailSource, imageLoader: ImageLoader) {
    val item = entry.item
    val found by produceState(details.known(item)?.let(::TitleDetail), details) {
        if (value != null) return@produceState
        delay(SETTLE_MS)
        value = TitleDetail(withTimeoutOrNull(DETAIL_WAIT_MS) { details.load(item) })
    }
    val shown by animateFloatAsState(if (found == null) 0f else 1f, NextMotion.focus(LocalLowEffects.current), label = "infoTitle")
    Box(Modifier.width(PANEL_WIDTH).height(TITLE_HEIGHT).graphicsLayer { alpha = shown }, contentAlignment = Alignment.BottomStart) {
        found?.let { Heading(entry.title, it.detail?.clearLogo, imageLoader) }
    }
    Facts(mediaFacts(item, found?.detail))
    Plot(item.displayItem().summary.orEmpty())
    watchState(item)?.let { Watched(it) }
}

@Composable
private fun PlainInfo(title: String, facts: List<String>, plot: String, imageLoader: ImageLoader) {
    Box(Modifier.height(TITLE_HEIGHT), contentAlignment = Alignment.BottomStart) { Heading(title, logo = null, imageLoader) }
    if (facts.isNotEmpty()) Facts(facts)
    Plot(plot)
}

@Composable
private fun Heading(title: String, logo: String?, imageLoader: ImageLoader) {
    val art = logo?.let { PlexArt(it, PlexArtSizes.LOGO) }
    LogoTitle(title, art, NextType.title, imageLoader, if (art == null) Modifier else Modifier.width(LOGO_WIDTH))
}

@Composable
private fun Facts(facts: List<String>) {
    FactsRow(facts, Modifier.padding(top = 10.dp))
}

@Composable
private fun Plot(text: String) {
    PlotText(text, maxLines = PLOT_LINES, fadeFrom = PLOT_FADE, modifier = Modifier.padding(top = 12.dp).fillMaxWidth())
}

@Composable
private fun Watched(state: WatchState) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    Box(Modifier.padding(top = 24.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(tokens.line)) {
        Spacer(Modifier.fillMaxWidth(state.fraction).fillMaxHeight().background(accent, CircleShape))
    }
    Row(
        Modifier.padding(top = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.done) NextIcon(NextGlyph.CHECK, accent, size = 12.dp)
        BasicText(state.label, style = NextType.meta.copy(color = tokens.dim), maxLines = 1)
    }
}
