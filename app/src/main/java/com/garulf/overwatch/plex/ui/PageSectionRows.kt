package com.garulf.overwatch.plex.ui

import coil3.ImageLoader
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.PageRow
import com.garulf.overwatch.ui.PageSection

/** The tiles for a Plex page's sections: person tiles for people, library capsules for titles. */
fun DetailsSection.toPageSection(imageLoader: ImageLoader, onOpenPage: (Page) -> Unit): PageSection = when (this) {
    is DetailsSection.People -> PageRow(
        key = key,
        title = title,
        items = people,
        itemKey = { it.key },
        tile = { person, modifier, onClick -> PersonTile(person, imageLoader, modifier, onClick) },
    )
    is DetailsSection.Posters -> PageRow(
        key = key,
        title = title,
        items = items,
        itemKey = { it.ratingKey },
        tile = { item, modifier, onClick ->
            PosterCard(item, LIBRARY_CAPSULE_WIDTH, imageLoader, onClick = onClick, onFocused = {}, modifier = modifier)
        },
        onOpen = { onOpenPage(pageFor(it)) },
    )
}
