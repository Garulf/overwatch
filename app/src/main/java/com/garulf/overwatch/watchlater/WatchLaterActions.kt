package com.garulf.overwatch.watchlater

import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.IOException
import kotlinx.coroutines.launch

internal val LocalWatchLater = compositionLocalOf<WatchLaterActions?> { null }

internal class WatchLaterActions(
    private val state: WatchLaterState,
    private val set: (String, String?) -> Unit,
) {
    val libraryId get() = state.libraryId
    fun action(item: PlexItem) = action(item.watchKey(state.libraryId), item.title)
    fun action(video: YouTubeVideo) = action(video.watchKey(), video.title)

    fun remove(key: String): WatchAction? {
        if (key !in state.titles || !state.allows(key)) return null
        return WatchAction("Remove from Watch Later") { set(key, null) }
    }

    private fun action(key: String?, title: String): WatchAction? {
        if (key == null || !state.allows(key)) return null
        return remove(key) ?: WatchAction("Save to Watch Later") { set(key, title) }
    }
}

internal class WatchAction(val label: String, val run: () -> Unit)

@Composable
internal fun rememberWatchLaterActions(watchLater: WatchLater, showMessage: (String) -> Unit): WatchLaterActions? {
    val state by watchLater.state.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    return remember(state, watchLater, showMessage) {
        val current = state ?: return@remember null
        WatchLaterActions(current) { key, title ->
            scope.launch {
                val changed = try {
                    watchLater.set(key, title)
                } catch (_: IOException) {
                    false
                }
                showMessage(when {
                    !changed -> "Couldn't update Watch Later."
                    title == null -> "Removed from Watch Later."
                    else -> "Saved to Watch Later."
                })
            }
        }
    }
}

internal fun Modifier.watchClick(action: WatchAction?, onClick: () -> Unit, ok: String = "Open"): Modifier {
    val hints = if (action == null) footerHints(FooterHint.ok(ok))
    else footerHints(FooterHint.ok(ok), FooterHint(FooterButton.HoldOk, action.label))
    return hints.combinedClickable(
        interactionSource = null, indication = null, onClick = onClick,
        onLongClickLabel = action?.label, onLongClick = action?.run,
    )
}
