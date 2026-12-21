package com.garulf.overwatch.plex

import androidx.compose.runtime.Composable
import com.garulf.overwatch.home.band.LocalLayout

internal fun PlexItem.forDisplay(hideSpoilers: Boolean): PlexItem =
    if (hideSpoilers && kind == PlexKind.EPISODE && viewCount == 0) {
        copy(thumb = grandparentArt ?: grandparentThumb, art = grandparentArt, summary = null)
    } else this

@Composable
internal fun PlexItem.displayItem() = forDisplay(LocalLayout.current.hideSpoilers)
