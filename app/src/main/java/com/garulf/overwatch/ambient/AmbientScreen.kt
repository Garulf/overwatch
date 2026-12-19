package com.garulf.overwatch.ambient

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.garulf.overwatch.home.WeatherGlyph
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.ui.FlatCrossfade
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private val neutral = Brush.linearGradient(listOf(OverwatchColors.Deep, Color(0xFF194463), OverwatchColors.Slate))
private val shade = Brush.verticalGradient(
    0f to Color.Transparent, 0.42f to Color.Transparent, 0.85f to Color(0xB506090D), 1f to Color(0xEE06090D),
)

private data class Photograph(val bitmap: ImageBitmap, val panel: AmbientPanel)

private suspend fun ImageLoader.load(context: Context, art: AmbientArt, lowEffects: Boolean): Photograph? {
    val size = if (lowEffects) PlexArtSizes.WIDE else PlexArtSizes.HERO
    val request = ImageRequest.Builder(context).data(PlexArt(art.path, size)).size(size.width, size.height).build()
    val result = withTimeoutOrNull(5_000) { execute(request) } as? SuccessResult ?: return null
    val bitmap = (result.image as? BitmapImage)?.bitmap ?: return null
    return Photograph(bitmap.asImageBitmap(), art.panel)
}

@Composable
internal fun AmbientScreen(
    now: Instant,
    options: AmbientOptions = AmbientOptions(),
    lowEffects: Boolean = true,
    weather: AmbientPanel? = null,
    favorites: List<AmbientPanel> = emptyList(),
    art: List<AmbientArt> = emptyList(),
    loader: ImageLoader? = null,
) {
    val context = LocalContext.current
    val interval = options.seconds * 1_000
    val animate = options.animate(lowEffects)
    var photo by remember { mutableStateOf<Photograph?>(null) }
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(art, interval, lowEffects) {
        suspend fun load(index: Int) = if (art.isEmpty()) null else loader?.load(context, art[index % art.size], lowEffects)
        photo = load(0)
        while (true) {
            delay(interval - 5_000L)
            val next = async { if (art.size == 1 && photo != null) photo else load(step + 1) }
            delay(5_000)
            photo = next.await() ?: photo
            step++
        }
    }

    val panel = ambientPanel(step, photo?.panel, weather, favorites)
    BoxWithConstraints(Modifier.fillMaxSize().background(neutral)) {
        if (animate && photo != null) {
            MovingArt(photo, interval)
        } else {
            photo?.let { Image(it.bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Spacer(Modifier.fillMaxSize().background(shade))
        val shift = when (step % 4) {
            0 -> 0.dp
            1 -> 5.dp
            2 -> (-3).dp
            else -> 2.dp
        }
        Row(
            Modifier.align(if (panel == null) Alignment.Center else Alignment.BottomCenter)
                .padding(horizontal = maxWidth * 0.06f, vertical = maxHeight * 0.08f)
                .offset(shift, -shift),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (panel != null) Caption(panel, Modifier.weight(1f))
            AmbientClock(now, centered = panel == null)
        }
    }
}

@Composable
private fun MovingArt(photo: Photograph?, interval: Int) {
    val motion = rememberInfiniteTransition(label = "ambient motion")
    val progress by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(interval, easing = LinearEasing), RepeatMode.Reverse),
        label = "ambient zoom",
    )
    FlatCrossfade(photo, durationMillis = 1_600, modifier = Modifier.fillMaxSize()) { frame ->
        if (frame != null) {
            Image(
                frame.bitmap, null,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1.025f + 0.075f * progress
                    scaleY = scaleX
                    translationX = size.width * (progress - 0.5f) * 0.022f
                },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun Caption(panel: AmbientPanel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.size(20.dp, 2.dp).background(OverwatchColors.Accent))
            Text(panel.heading, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, color = OverwatchColors.Soft)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            panel.weather?.let { WeatherGlyph(it, panel.day, Modifier.size(40.dp)) }
            Text(
                panel.title, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = OverwatchColors.Text,
            )
        }
        Text(panel.detail, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = OverwatchColors.Soft)
    }
}

@Composable
private fun AmbientClock(now: Instant, centered: Boolean) {
    val local = now.atZone(ZoneId.systemDefault())
    val time = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.End) {
        Text(
            local.format(DateTimeFormatter.ofPattern(time)), color = OverwatchColors.Text,
            fontWeight = FontWeight.Light, fontSize = if (centered) 64.sp else 44.sp, maxLines = 1,
        )
        Text(local.format(DateTimeFormatter.ofPattern("EEE, MMM d")), color = OverwatchColors.Soft, fontSize = 16.sp)
    }
}
