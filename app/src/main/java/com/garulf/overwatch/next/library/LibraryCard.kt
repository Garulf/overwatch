package com.garulf.overwatch.next.library

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.mediaClick
import com.garulf.overwatch.plex.ui.progressOf

internal fun layoutFor(entries: List<LibraryEntry>, asList: Boolean): SectionLayout = when {
    asList || entries.all { it is LibraryEntry.Channel } -> SectionLayout.ROWS
    entries.all { it is LibraryEntry.Title && it.isEpisode } -> SectionLayout.PICTURES
    else -> SectionLayout.POSTERS
}

internal fun sortTitles(entries: List<LibraryEntry>): List<String> =
    entries.map { entry -> (entry as? LibraryEntry.Title)?.item?.titleSort ?: entry.title }

@Composable
internal fun libraryClick(entry: LibraryEntry, open: () -> Unit): Modifier =
    if (entry is LibraryEntry.Title) Modifier.mediaClick(entry.item, open)
    else Modifier.clickable(interactionSource = null, indication = null, onClick = open)

@Composable
internal fun LibraryCard(entry: LibraryEntry, shape: NextShape, focused: Boolean, imageLoader: ImageLoader, modifier: Modifier) {
    NextCard(
        shape = shape,
        title = entry.title,
        subtitle = entry.subtitle,
        focused = focused,
        modifier = modifier,
        progress = (entry as? LibraryEntry.Title)?.let { progressOf(it.item) } ?: 0f,
        labelled = true,
    ) {
        CardPicture(entryPicture(entry, shape), entry.title, imageLoader)
    }
}

@Composable
private fun entryPicture(entry: LibraryEntry, shape: NextShape): PlexArt? = when (entry) {
    is LibraryEntry.Title ->
        if (shape == NextShape.WIDE) (episodePath(entry.item.displayItem()) ?: entry.item.grandparentArt)?.let { PlexArt(it, PlexArtSizes.EPISODE) }
        else posterPath(entry.item)?.let { PlexArt(it, PlexArtSizes.POSTER) }
    is LibraryEntry.Group -> entry.collection.poster?.let { PlexArt(it, PlexArtSizes.POSTER) }
    is LibraryEntry.Channel -> null
}
