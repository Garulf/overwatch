package com.garulf.overwatch.games.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.ArtworkChoices

internal val LocalArtwork = compositionLocalOf<ArtworkChoices> { emptyMap() }

@Composable
internal fun CustomArtwork(
    url: String?,
    title: String,
    imageLoader: ImageLoader,
    fallback: @Composable () -> Unit,
) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url == null || failed) {
        fallback()
    } else {
        AsyncImage(
            model = url,
            contentDescription = title,
            imageLoader = imageLoader,
            onError = { failed = true },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
