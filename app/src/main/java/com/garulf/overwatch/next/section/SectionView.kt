package com.garulf.overwatch.next.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.shell.ShellEvent

/**
 * What a section is showing. [entries] is null while it loads, and [message] stands in while there are none.
 * [id] tells one view from another, and views with the same [place] share the card they were left on.
 */
internal data class SectionView<out E : CardEntry>(
    val id: Any,
    val place: String,
    val title: String,
    val entries: List<E>?,
    val message: String,
    val count: String? = null,
    val narrowing: List<String> = emptyList(),
) {
    fun has(key: String) = entries.orEmpty().any { it.key == key }
}

/** How a section draws its cards. [info] fills the space beside them. */
internal class CardLook<E : CardEntry>(
    val layout: (List<E>) -> SectionLayout,
    val letters: (SectionView<E>) -> List<String>,
    val art: (E) -> BackdropSource?,
    val click: @Composable (E) -> Modifier,
    val card: @Composable (entry: E, layout: SectionLayout, focused: Boolean, modifier: Modifier) -> Unit,
    val info: @Composable (E) -> Unit = {},
)

/** What a section needs from the shell around it. */
@Immutable
internal class SectionShell(val overlayOpen: Boolean, val onEvent: (ShellEvent) -> Unit, val sceneLoader: NextSceneLoader)
