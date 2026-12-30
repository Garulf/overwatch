package com.garulf.overwatch.next.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.music.MusicItem
import com.garulf.overwatch.music.MusicPicture
import com.garulf.overwatch.music.MusicView
import com.garulf.overwatch.music.MusicViewModel
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.rememberViewChoice
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.shell.MenuItem
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter

/** Music Assistant's library. [canOpenApp] is whether Music Assistant TV is here to take over the playing. */
@Composable
internal fun NextMusicScreen(viewModel: MusicViewModel, imageLoader: ImageLoader, shell: SectionShell, canOpenApp: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val note by viewModel.note.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onOpen()
        onPauseOrDispose {}
    }
    val nav = remember { SectionNav(MenuItem.MUSIC) }
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val tiles = remember(state.items, state.view) { state.items?.let { tiles(it, state.view) } }
    val view = remember(state, tiles) { sectionView(state, tiles) }
    val choice = rememberViewChoice(state.view)

    fun arriveAt(next: MusicView) {
        choice.expect { it == next }
        nav.hold()
    }

    val show = { next: MusicView ->
        if (next == state.view) {
            choice.forget()
            nav.focusContent()
        } else {
            places.at(next.place).startOver()
            viewModel.show(next)
            arriveAt(next)
        }
        Unit
    }
    val open = { item: MusicItem ->
        if (item.kind.opens) {
            val next = MusicView.Inside(item)
            places.at(next.place).startOver()
            viewModel.open(item)
            arriveAt(next)
        } else {
            viewModel.play(item)
        }
    }
    BackHandler(enabled = !shell.overlayOpen && !nav.rail.open && state.view is MusicView.Inside) {
        viewModel.back()?.let(::arriveAt)
    }
    LaunchedEffect(state.choosingPlayer) {
        if (!state.choosingPlayer) return@LaunchedEffect
        nav.rail.menu = PLAYER_ROW
        viewModel.playerMenuShown()
    }
    LaunchedEffect(nav, viewModel) {
        snapshotFlow { nav.rail.menu }.drop(1).filter { it == null }.collect { viewModel.playerMenuClosed() }
    }

    val actions = MusicRailActions(
        links = nav.links(shell.onEvent),
        show = show,
        playAll = { shuffle ->
            viewModel.playAll(shuffle)
            nav.focusContent()
        },
        choosePlayer = { player ->
            viewModel.choosePlayer(player)
            nav.focusContent()
        },
        setOpenApp = viewModel::setOpenApp.takeIf { canOpenApp },
    )
    NextScreen {
        CardSection(
            section = MenuItem.MUSIC,
            view = view,
            isCurrent = { it.id == state.view && choice.hasArrived(state.view) },
            nav = nav,
            places = places,
            shell = shell,
            setup = null,
            note = note ?: state.failure.takeUnless { tiles.isNullOrEmpty() },
            rows = musicRows(state, actions),
            look = CardLook<MusicTile>(
                layout = { it.first().view.layout },
                letters = ::letters,
                art = { tile -> pictureOf(tile.item, tile.view)?.let { ImageBackdrop(it.url(MusicPicture.LARGE)) } },
                click = { tile -> Modifier.clickable(interactionSource = null, indication = null) { open(tile.item) } },
                card = { tile, layout, focused, modifier ->
                    if (layout.shape == null) MusicRow(tile.item, tile.view, focused, modifier)
                    else MusicCard(tile.item, focused, imageLoader, modifier)
                },
                info = { MusicInfo(it.item, it.view, viewModel::about, imageLoader) },
            ),
        )
    }
}
