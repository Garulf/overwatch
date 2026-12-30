package com.garulf.overwatch.next.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.play.formatStatDuration
import java.util.Locale

private val scoreSources = listOf(RatingSource.IMDB, RatingSource.TMDB)
private val channels = Regex("""\d\.\d""")

internal val PlexItem.episodeNumber: String?
    get() = if (kind == PlexKind.EPISODE && parentIndex != null && index != null) "S$parentIndex E$index" else null

internal val PlexItem.episodeLabel: String?
    get() = if (kind == PlexKind.EPISODE) listOfNotNull(episodeNumber, title).joinToString(" · ") else null

internal val PlexItem.runtime: String? get() = formatStatDuration(durationMs)?.replace(" min", " m")

/** Year or episode, runtime, score, resolution and sound. [detail] adds what the library list leaves out. */
internal fun mediaFacts(item: PlexItem, detail: PlexDetail?): List<String> = richFacts(item, detail?.rich, detail?.item?.resolution)

internal fun richFacts(
    item: PlexItem,
    rich: PlexRichDetail?,
    resolution: String? = null,
    certificate: String? = null,
): List<String> {
    val score = scoreSources.firstNotNullOfOrNull { source -> rich?.ratings?.firstOrNull { it.source == source } }
    return listOfNotNull(
        item.episodeNumber ?: item.year?.toString(),
        item.runtime,
        score?.let { String.format(Locale.US, "%.1f/10", it.value) },
        certificate?.let { "Rated $it" },
    ) + streamFacts(resolution ?: item.resolution, rich?.video, rich?.audio)
}

internal fun streamFacts(resolution: String?, video: String?, audio: String?): List<String> {
    val picture = video?.split(" · ") ?: listOfNotNull(resolutionLabel(resolution))
    val sound = when {
        audio == null -> null
        audio.contains("Atmos", ignoreCase = true) -> "Atmos"
        else -> channels.find(audio)?.value
    }
    return picture + listOfNotNull(sound)
}

private fun resolutionLabel(resolution: String?): String? = when {
    resolution.isNullOrBlank() -> null
    resolution.all(Char::isDigit) -> "${resolution}p"
    else -> resolution.uppercase(Locale.US)
}

/** [facts] in a line, then the quieter [asides]. */
@Composable
internal fun FactsRow(facts: List<String>, modifier: Modifier = Modifier, asides: List<String> = emptyList()) {
    val style = NextType.meta.copy(color = LocalNextTokens.current.screen)
    val quiet = NextType.meta.copy(color = LocalNextTokens.current.dim)
    Row(modifier.height(15.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        facts.forEach { BasicText(it, style = style, maxLines = 1) }
        asides.forEach { BasicText(it, style = quiet, maxLines = 1) }
    }
}

/** A plot that fades out at its foot, from [fadeFrom] of its height, when it is too long for [maxLines]. */
@Composable
internal fun PlotText(
    text: String,
    maxLines: Int,
    fadeFrom: Float,
    modifier: Modifier = Modifier,
    ink: Color = LocalNextTokens.current.screen,
) {
    var cut by remember(text) { mutableStateOf(false) }
    val style = if (cut) {
        NextType.body.copy(brush = Brush.verticalGradient(fadeFrom to ink, 0.95f to Color.Transparent))
    } else {
        NextType.body.copy(color = ink)
    }
    BasicText(
        text = text,
        style = style,
        maxLines = maxLines,
        overflow = TextOverflow.Clip,
        onTextLayout = { cut = it.hasVisualOverflow },
        modifier = modifier,
    )
}
