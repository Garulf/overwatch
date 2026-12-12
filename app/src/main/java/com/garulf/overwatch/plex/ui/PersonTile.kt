package com.garulf.overwatch.plex.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.ui.LocalLowEffects

val PERSON_TILE_WIDTH = 96.dp
private val PORTRAIT = 72.dp
private val RING_WIDTH = 2.25.dp
private val RING_OUTSET = 1.5.dp
private const val FOCUS_SCALE = 1.053f
private const val SCALE_IN_MS = 300
private const val SCALE_OUT_MS = 100
private const val UNFOCUSED_DIM = 0.1f
private val ScaleEasing = CubicBezierEasing(0.16f, 0.86f, 0.43f, 0.99f)
private val NoPhotoFill = Color(0xFFACB2C9).copy(alpha = 0.14f)
private val SubtitleColor = Color(0xFF8B929A)
private val FocusedSubtitleColor = Color(0xFFDCDEDF)

/** A cast or crew member on a page: name, and the character or job under it. */
data class PersonCard(val key: String, val name: String, val subtitle: String?, val thumb: String?)

fun initialsOf(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.let { listOfNotNull(it.firstOrNull(), it.drop(1).lastOrNull()) }
        .joinToString("") { it.take(1).uppercase() }

@Composable
fun PersonTile(person: PersonCard, imageLoader: ImageLoader, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }
    val lowEffects = LocalLowEffects.current
    LaunchedEffect(focused, lowEffects) {
        val target = if (focused) FOCUS_SCALE else 1f
        when {
            lowEffects -> scale.snapTo(target)
            focused -> scale.animateTo(target, tween(SCALE_IN_MS, easing = ScaleEasing))
            else -> scale.animateTo(target, tween(SCALE_OUT_MS))
        }
    }
    Column(
        modifier
            .width(PERSON_TILE_WIDTH)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(PORTRAIT)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .then(if (focused) Modifier.border(RING_WIDTH, Color.White, CircleShape) else Modifier)
                .padding(if (focused) RING_WIDTH + RING_OUTSET else 0.dp),
        ) {
            Portrait(person, imageLoader, dimmed = !focused)
        }
        Text(
            person.name,
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        person.subtitle?.let {
            Text(
                it,
                color = if (focused) FocusedSubtitleColor else SubtitleColor,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 1.5.dp),
            )
        }
    }
}

@Composable
private fun Portrait(person: PersonCard, imageLoader: ImageLoader, dimmed: Boolean) {
    var failed by remember(person.thumb) { mutableStateOf(person.thumb == null) }
    Box(Modifier.fillMaxSize().clip(CircleShape).background(NoPhotoFill), contentAlignment = Alignment.Center) {
        if (failed) {
            Text(initialsOf(person.name), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        } else {
            val art = remember(person.thumb) { person.thumb?.let { PlexArt(it, PlexArtSizes.PERSON) } }
            AsyncImage(
                model = art,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (dimmed) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = UNFOCUSED_DIM)))
    }
}
