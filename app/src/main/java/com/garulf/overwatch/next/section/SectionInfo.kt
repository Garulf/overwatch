package com.garulf.overwatch.next.section

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.LogoTitle
import com.garulf.overwatch.next.ui.PlotText

private const val PLOT_LINES = 10
private const val PLOT_FADE = 0.85f
private val LOGO_WIDTH = 200.dp
internal val INFO_WIDTH = 258.dp
internal val INFO_TITLE_HEIGHT = 66.dp

/** What the focused card is, beside the grid: its [logo] or name, then [facts] and [plot]. */
@Composable
internal fun SectionInfo(title: String, logo: Any?, facts: List<String>, plot: String, imageLoader: ImageLoader) {
    Column(Modifier.width(INFO_WIDTH)) {
        Box(Modifier.height(INFO_TITLE_HEIGHT), contentAlignment = Alignment.BottomStart) { InfoHeading(title, logo, imageLoader) }
        if (facts.isNotEmpty()) InfoFacts(facts)
        InfoPlot(plot)
    }
}

@Composable
internal fun InfoHeading(title: String, logo: Any?, imageLoader: ImageLoader) {
    LogoTitle(title, logo, NextType.title, imageLoader, if (logo == null) Modifier else Modifier.width(LOGO_WIDTH))
}

@Composable
internal fun InfoFacts(facts: List<String>) {
    FactsRow(facts, Modifier.padding(top = 10.dp))
}

@Composable
internal fun InfoPlot(text: String) {
    PlotText(text, maxLines = PLOT_LINES, fadeFrom = PLOT_FADE, modifier = Modifier.padding(top = 12.dp).fillMaxWidth())
}
