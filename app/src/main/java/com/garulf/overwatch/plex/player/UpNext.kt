package com.garulf.overwatch.plex.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import com.garulf.overwatch.next.player.NextUpNextCard
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatRemaining
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

private const val COUNTDOWN_MS = 10_000

internal class UpNextCountdown {
    private var remainingMs by mutableIntStateOf(COUNTDOWN_MS)
    val seconds by derivedStateOf { (remainingMs + 999) / 1000 }
    val fraction get() = remainingMs.toFloat() / COUNTDOWN_MS
    var active by mutableStateOf(true)
        private set

    fun cancel() {
        active = false
    }

    suspend fun run(advance: () -> Unit) {
        while (active && remainingMs > 0) {
            delay(100)
            remainingMs -= 100
        }
        if (active) {
            cancel()
            advance()
        }
    }
}

@Composable
internal fun UpNext(
    item: PlexItem,
    next: () -> Unit,
    exit: () -> Unit,
    modifier: Modifier = Modifier,
    watchCredits: (() -> Unit)? = null,
    buffering: Boolean = false,
    imageLoader: ImageLoader? = null,
    countdown: UpNextCountdown = remember { UpNextCountdown() },
) {
    val play = remember { FocusRequester() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val advance by rememberUpdatedState(next)
    LaunchedEffect(Unit) { play.requestFocusIfAttached() }
    LaunchedEffect(countdown, countdown.active, buffering, lifecycle) {
        if (!countdown.active || buffering) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            countdown.run { advance() }
        }
    }

    val accent = LocalAccent.current
    val ended = watchCredits == null
    val playNow = {
        countdown.cancel()
        next()
    }
    val leaveLabel = when {
        !ended -> "Watch credits"
        item.kind == PlexKind.EPISODE -> "Back to show"
        else -> "Back to library"
    }
    val leave = {
        countdown.cancel()
        (watchCredits ?: exit)()
    }
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextUpNextCard(item, ended, countdown, leaveLabel, playNow, leave, play, imageLoader, modifier)
        return
    }
    val background = Brush.horizontalGradient(listOf(OverwatchColors.Slate, OverwatchColors.Band))
    Column(
        modifier.padding(32.dp).width(if (ended) 560.dp else 428.dp).background(background),
    ) {
        Box(
            Modifier.fillMaxWidth().height(3.dp).background(OverwatchColors.Card).drawBehind {
                if (countdown.active) drawRect(accent, size = size.copy(width = size.width * countdown.fraction))
            },
        )
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", Modifier.weight(1f), color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (countdown.active) {
                    Text("Playing in ${countdown.seconds}s", color = OverwatchColors.Soft, fontSize = 14.sp)
                }
            }
            EpisodePreview(item.displayItem(), imageLoader)
            if (ended) item.displayItem().summary?.takeIf(String::isNotBlank)?.let {
                Text(it, color = OverwatchColors.Soft, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NextAction("Play now", PlayerIcons.Play, Modifier.weight(1f).focusRequester(play), playNow)
                NextAction(
                    leaveLabel,
                    PlayerIcons.Back,
                    Modifier.weight(1f).onFocusChanged { if (it.isFocused) countdown.cancel() },
                    leave,
                )
            }
        }
    }
}

@Composable
private fun EpisodePreview(item: PlexItem, imageLoader: ImageLoader?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val art = episodePath(item) ?: item.grandparentArt
        if (art != null && imageLoader != null) {
            AsyncImage(
                model = PlexArt(art, PlexArtSizes.EPISODE),
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(144.dp, 81.dp).background(OverwatchColors.Card),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item.grandparentTitle?.let {
                Text(it, color = OverwatchColors.Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                item.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val numbers = episodeNumbers(item).joinToString(" ").takeIf(String::isNotEmpty)
            Text(
                listOfNotNull(numbers, formatRemaining(item)).joinToString("   ·   "),
                color = OverwatchColors.Soft, fontSize = 13.sp, maxLines = 1,
            )
        }
    }
}

@Composable
private fun NextAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val tint = if (focused) OverwatchColors.Deep else Color.White
    Row(
        modifier.height(42.dp).onFocusChanged { focused = it.isFocused }
            .focusOutline(focused, LocalAccent.current)
            .background(if (focused) Color.White else OverwatchColors.Card)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Image(icon, contentDescription = null, modifier = Modifier.size(22.dp), colorFilter = ColorFilter.tint(tint))
        Text(label, color = tint, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
    }
}
