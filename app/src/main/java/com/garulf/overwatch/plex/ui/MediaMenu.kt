package com.garulf.overwatch.plex.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.play.HandoffResult
import com.garulf.overwatch.plex.play.formatStatDuration
import com.garulf.overwatch.plex.player.remainingQueueMs
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.WatchAction
import com.garulf.overwatch.watchlater.watchClick
import com.garulf.overwatch.watchlater.watchKey
import com.garulf.overwatch.home.band.LocalHomeEditor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class MediaMenu {
    var item by mutableStateOf<PlexItem?>(null)
}

internal val LocalMediaMenu = compositionLocalOf<MediaMenu?> { null }

@Composable
internal fun Modifier.mediaClick(item: PlexItem, open: () -> Unit): Modifier {
    val menu = LocalMediaMenu.current
    val action = if (menu != null) WatchAction("Options") { menu.item = item } else LocalWatchLater.current?.action(item)
    return watchClick(action, open)
}

@Composable
internal fun MediaMenuHost(app: AppContainer, profile: ProfileId, open: (Page) -> Unit, message: (String) -> Unit) {
    val menu = LocalMediaMenu.current ?: return
    val scope = rememberCoroutineScope()
    val item = menu.item ?: return
    val viewer by remember(profile) { app.plexRepository.viewer(profile) }.collectAsStateWithLifecycle(null)
    val builtIn by app.plexHandoff.builtIn.collectAsStateWithLifecycle(false)
    val later = LocalWatchLater.current
    val watch = later?.action(item)
    val editor = LocalHomeEditor.current
    val shortcut = item.watchKey(later?.libraryId)?.takeIf { item.kind == PlexKind.SHOW }?.let { editor?.shortcut(it, item.title) }
    val close = { menu.item = null }
    var queueOpen by remember { mutableStateOf(false) }
    val current = viewer
    val queue = app.tonight
    val queued = current?.let(queue::items).orEmpty()
    fun play(title: PlexItem) {
        close()
        scope.launch {
            if (current == null || app.profileSession.personal.value != profile || app.plexRepository.viewer(profile).first() != current) {
                message(PLEX_UNREACHABLE_MESSAGE)
                return@launch
            }
            if (app.plexHandoff.resumeFromHome(title, profile) != HandoffResult.Started) message("Couldn't play this title.")
        }
    }
    SettingsOverlay(close) {
        if (queueOpen && current != null && queued.isNotEmpty()) {
            QueueMenu(app, current, queued, ::play) { queueOpen = false }
        } else {
            val actions = buildList<WatchAction> {
                if (item.kind == PlexKind.MOVIE || item.kind == PlexKind.EPISODE) {
                    add(WatchAction(if (item.viewOffsetMs > 0) "Resume" else "Play") { play(item) })
                    if (builtIn && current != null) {
                        add(WatchAction("Play next") { queue.add(current, item, true); queueOpen = true })
                        add(WatchAction("Add to queue") { queue.add(current, item, false); queueOpen = true })
                    }
                    add(WatchAction(if (isWatched(item)) "Mark unwatched" else "Mark watched") {
                        scope.launch {
                            if (!app.plexRepository.setWatched(item, !isWatched(item), profile)) message(PLEX_UNREACHABLE_MESSAGE)
                            close()
                        }
                    })
                }
                if (builtIn && queued.isNotEmpty()) add(WatchAction("View queue (${queued.size})") { queueOpen = true })
                if (shortcut != null) add(WatchAction(shortcut.label) { shortcut.run(); close() })
                if (watch != null) add(WatchAction(watch.label) { watch.run(); close() })
                item.grandparentRatingKey?.takeIf { item.kind == PlexKind.EPISODE }?.let { id ->
                    add(WatchAction("Go to show") { close(); open(Page.Show(id)) })
                }
                add(WatchAction("Details") { close(); open(pageFor(item)) })
            }
            ChoiceModal(item.title, listOf(actions.map { ModalRow(it, it.label) }), onChoose = { it.run() }, onDismiss = close)
        }
    }
}

@Composable
private fun QueueMenu(app: AppContainer, viewer: PlexViewer, items: List<PlexItem>, play: (PlexItem) -> Unit, close: () -> Unit) {
    val queue = app.tonight
    var selected by remember { mutableStateOf<Int?>(null) }
    val index = selected
    val total = formatStatDuration(remainingQueueMs(items)) ?: "Runtime unknown"
    key(index, items) {
        if (index == null || index !in items.indices) {
            val rows = items.mapIndexed { i, title -> ModalRow(i, "${i + 1}. ${title.title}", formatStatDuration(title.durationMs)) }
            ChoiceModal("Tonight · $total", listOf(listOf(ModalRow(-1, "Play queue")), rows, listOf(ModalRow(-2, "Clear queue"))),
                onChoose = { choice ->
                    when (choice) {
                        -1 -> play(items.first())
                        -2 -> { queue.clear(); close() }
                        else -> selected = choice
                    }
                }, onDismiss = close)
        } else {
            val rows = listOfNotNull(
                ModalRow(-1, "Move up").takeIf { index > 0 },
                ModalRow(1, "Move down").takeIf { index < items.lastIndex },
                ModalRow(0, "Remove"),
            )
            ChoiceModal(items[index].title, listOf(rows), onChoose = { delta ->
                if (delta == 0) queue.remove(viewer, items[index].ratingKey) else queue.move(viewer, index, delta)
                selected = null
                if (queue.items(viewer).isEmpty()) close()
            }, onDismiss = { selected = null })
        }
    }
}
