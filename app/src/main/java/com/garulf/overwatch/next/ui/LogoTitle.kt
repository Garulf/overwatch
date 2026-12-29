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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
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
        val ink = LocalNextTokens.current.run { screen.takeIf { light } }
        val context = LocalContext.current
        val request = remember(logo, ink) {
            ImageRequest.Builder(context).data(logo).apply { if (ink != null) transformations(InkedLogo(ink)) }.build()
        }
        AsyncImage(
            model = request,
            contentDescription = title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { missing = true },
            modifier = modifier.fillMaxSize(),
        )
    }
}
