package com.garulf.overwatch.next.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.next.theme.LocalNextTokens

/** A title's logo at the foot of the space it is given, or its name when there is no logo to show. */
@Composable
internal fun LogoTitle(title: String, logo: Any?, style: TextStyle, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    var missing by remember(logo) { mutableStateOf(logo == null) }
    if (missing) {
        BasicText(
            text = title,
            style = style.copy(color = LocalNextTokens.current.screen),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    } else {
        AsyncImage(
            model = logo,
            contentDescription = title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { missing = true },
            modifier = modifier.fillMaxSize(),
        )
    }
}
