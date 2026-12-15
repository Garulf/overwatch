package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchColors

internal val GameCardColor = Color(0xFF2D3B48)

fun GameEntry.capsuleModel(hostId: String): Any? = when {
    steam != null -> SteamArt(steam.appId, SteamArtKind.CAPSULE)
    hostApp != null -> HostAppArt(hostId, hostApp.appId)
    else -> null
}

fun gameBackdrop(entry: GameEntry, hostId: String): BackdropSource? = when {
    entry.artAppId != null -> ImageBackdrop(SteamArt(entry.artAppId, SteamArtKind.HEADER))
    entry.hostApp != null -> ImageBackdrop(entry.gridArt(GridKind.HERO) ?: HostAppArt(hostId, entry.hostApp.appId))
    else -> null
}

/** Portrait capsule art. When it is missing, the Steam header (if there is one) is cropped to cover the card; otherwise the title shows. */
@Composable
fun GameCapsuleArt(entry: GameEntry, imageLoader: ImageLoader, modifier: Modifier = Modifier, hostId: String) {
    val cover = LocalArtwork.current[entry.key]?.get(GridKind.COVER)
    Box(modifier) {
        CustomArtwork(cover, entry.title, imageLoader) {
            val model = entry.capsuleModel(hostId)
            var failed by remember(model) { mutableStateOf(model == null) }
            if (failed) {
                GameTitleCard(entry, imageLoader)
            } else {
                AsyncImage(
                    model = model,
                    contentDescription = entry.title,
                    imageLoader = imageLoader,
                    onError = { failed = true },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun GameTitleCard(entry: GameEntry, imageLoader: ImageLoader) {
    var covered by remember(entry.key) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(GameCardColor)) {
        if (!covered) GameTitle(entry)
        entry.steam?.let {
            AsyncImage(
                model = SteamArt(it.appId, SteamArtKind.HEADER),
                contentDescription = entry.title,
                imageLoader = imageLoader,
                onSuccess = { covered = true },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun GameTitle(entry: GameEntry) {
    Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(
            text = entry.title,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
