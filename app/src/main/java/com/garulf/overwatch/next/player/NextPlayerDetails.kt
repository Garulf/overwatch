package com.garulf.overwatch.next.player

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.garulf.overwatch.next.details.DetailAction
import com.garulf.overwatch.next.details.DetailScreen
import com.garulf.overwatch.next.details.PLAY_KEY
import com.garulf.overwatch.next.details.PlayControls
import com.garulf.overwatch.next.details.Showing
import com.garulf.overwatch.next.details.cardRows
import com.garulf.overwatch.next.details.mediaContent
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.playingNow
import com.garulf.overwatch.plex.ui.episodeSections
import com.garulf.overwatch.plex.ui.movieSections

internal val PlayerSession.audioLabel: String?
    get() = part.tracks.firstOrNull { it.kind == StreamKind.AUDIO && it.id == selection.audio }?.label

@Composable
internal fun NextPlayerDetails(session: PlayerSession, imageLoader: ImageLoader?, close: () -> Unit) {
    BackHandler(onBack = close)
    val context = LocalContext.current
    val loader = imageLoader ?: SingletonImageLoader.get(context)
    val scenes = remember(loader) { NextSceneLoader(context, loader) }
    val item = session.media.item
    var revealed by remember { mutableStateOf(false) }
    val shown = if (revealed) item else item.displayItem()
    val hidden = shown !== item
    val content = remember(shown, hidden, session.part, session.selection, session.version, session.duration, session.speed) {
        val streams = session.part.tracks.map {
            val selected = if (it.kind == StreamKind.AUDIO) session.selection.audio else session.selection.subtitles
            PlexStream(it.id, it.kind, it.label, it.id == selected)
        }
        val rich = session.media.detail.rich?.copy(video = session.version.video, audio = session.audioLabel)
        val detail = session.media.detail.copy(streams = streams, rich = rich)
        val sections = if (item.kind == PlexKind.EPISODE) {
            episodeSections(shown, rich, season = null, show = null)
        } else {
            movieSections(shown, rich, related = emptyList(), collection = emptyList())
        }
        val pills = listOfNotNull(
            DetailAction(PLAY_KEY, "Back to video", run = close),
            DetailAction("restart", "Play from beginning") {
                session.seek(0)
                session.player.play()
                close()
            },
            DetailAction("reveal", "Reveal episode details") { revealed = true }.takeIf { hidden },
        )
        mediaContent(
            shown.copy(viewOffsetMs = session.position, durationMs = session.duration),
            detail, rich, PlayControls(pills), sections.cardRows(), ready = true,
            showing = Showing(session.duration, session.position, session.speed),
        )
    }
    DetailScreen(content.copy(asides = content.asides + session.playingNow), null, loader, scenes, onOpenPage = {})
}
