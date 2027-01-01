package com.garulf.overwatch.next.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.FocusAnchor
import com.garulf.overwatch.next.section.PageMessage
import com.garulf.overwatch.next.section.SectionFrame
import com.garulf.overwatch.next.section.SectionHeader
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.nextLabel
import com.garulf.overwatch.plex.live.GUIDE_SPAN_MS
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveView
import com.garulf.overwatch.plex.live.LiveViewModel
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LivePreview
import com.garulf.overwatch.shell.MenuItem
import kotlinx.coroutines.delay

private const val NOTE_MS = 4_000L

/**
 * Live channels: a guide to the coming hours, or what is on now as cards. [onWatch] gets the list to change channels in,
 * and [lastWatched] is the channel it ended on, once. [preview] plays the channel the guide is on.
 */
@Composable
internal fun NextLiveScreen(
    viewModel: LiveViewModel,
    imageLoader: ImageLoader,
    shell: SectionShell,
    onWatch: (LiveChannel, LiveList) -> Unit,
    lastWatched: () -> String? = { null },
    preview: LivePreview? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tick by rememberMinuteTick()
    val now = tick.toEpochMilli()
    val nav = remember { SectionNav(MenuItem.LIVE_TV) }
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val tiles = remember(state, now) { state.tiles(now) }
    LifecycleResumeEffect(viewModel) {
        viewModel.onOpen()
        val index = lastWatched()?.let { id -> state.channels?.indexOfFirst { it.id == id } } ?: -1
        if (index >= 0) {
            places.at(state.view.title).moveTo(state.channels.orEmpty()[index].id, index)
            nav.hold()
        }
        onPauseOrDispose {}
    }
    val clockTime = rememberClockTime()
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        delay(NOTE_MS)
        message = null
    }

    val show = { next: LiveView ->
        if (next == state.view) {
            if (state.failure != null) viewModel.onOpen()
            nav.focusContent()
        } else {
            places.at(next.title).startOver()
            viewModel.show(next)
            nav.hold()
        }
        Unit
    }
    val favorite = { tile: LiveTile ->
        message = if (tile.favorite) "Removed from favorites" else "Added to favorites"
        viewModel.toggleFavorite(tile.channel)
    }
    val watch = { channel: LiveChannel -> onWatch(channel, LiveList(state.view.listTitle, state.channels.orEmpty())) }
    BackHandler(enabled = !shell.overlayOpen && !nav.rail.open && state.view != LiveView.Guide) { show(LiveView.Guide) }

    val overlayOpen by rememberUpdatedState(shell.overlayOpen)
    val rows = liveRows(state, nav.links(shell.onEvent), show)
    val view = SectionView(
        id = state.view,
        place = state.view.title,
        title = state.view.title,
        entries = tiles,
        message = if (tiles == null) "Loading…" else state.failure ?: emptyText(state.view),
        count = tiles?.size?.let { if (it == 1) "1 channel" else "$it channels" },
    )
    val note = message ?: state.failure.takeUnless { tiles.isNullOrEmpty() }
    NextScreen {
        if (state.view != LiveView.OnNow) {
            SectionFrame(MenuItem.LIVE_TV, nav, shell, rows, art = { null }) {
                SectionHeader(MenuItem.LIVE_TV.nextLabel, view, note)
                FocusAnchor(nav.cards, onLeft = { nav.focusRail() })
                if (tiles.isNullOrEmpty()) {
                    SideEffect { nav.target = { null } }
                    PageMessage(view.message)
                } else {
                    val from = guideStart(now)
                    key(state.view) {
                        LiveTimeline(
                            state, tiles, from, from + GUIDE_SPAN_MS, now, nav, places.at(view.place), overlayOpen, imageLoader, preview,
                            fill = viewModel::fill,
                            onWatch = { watch(it.channel) },
                            onLater = { message = "${it.heading} starts at ${clockTime(it.startMs)}" },
                            onHold = favorite,
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    withFrameNanos {}
                    if (!overlayOpen && !nav.rail.open) nav.focusContent()
                }
            }
        } else {
            CardSection(
                section = MenuItem.LIVE_TV,
                view = view,
                isCurrent = { it.id == state.view },
                nav = nav,
                places = places,
                shell = shell,
                setup = null,
                note = note,
                rows = rows,
                look = CardLook<LiveTile>(
                    layout = { SectionLayout.PICTURES },
                    letters = { emptyList() },
                    art = { tile -> tile.now?.picture?.let(::ImageBackdrop) },
                    click = { tile ->
                        Modifier.combinedClickable(
                            interactionSource = null,
                            indication = null,
                            onClick = { watch(tile.channel) },
                            onLongClick = { favorite(tile) },
                        )
                    },
                    card = { tile, _, focused, modifier -> LiveCard(tile, now, focused, imageLoader, modifier, viewModel::fill) },
                    info = { LiveInfo(it, imageLoader) },
                ),
            )
        }
    }
}
