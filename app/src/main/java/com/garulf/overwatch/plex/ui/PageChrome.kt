package com.garulf.overwatch.plex.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.ui.PageHero

/** A Plex page's hero: the art and logo paths become sized Plex art models. */
@Composable
fun PlexHero(
    artPath: String?,
    logoPath: String?,
    title: String,
    kicker: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val art = remember(artPath) { artPath?.let { PlexArt(it, PlexArtSizes.HERO) } }
    val logo = remember(logoPath) { logoPath?.let { PlexArt(it, PlexArtSizes.LOGO) } }
    PageHero(art, logo, title, kicker, imageLoader, modifier)
}
