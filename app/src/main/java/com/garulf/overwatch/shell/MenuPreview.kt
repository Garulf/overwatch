package com.garulf.overwatch.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun MenuPreview(section: MenuItem, home: HomeViewModel) {
    val state by home.state.collectAsStateWithLifecycle()
    val titles = state.shelf.orEmpty().mapNotNull { card ->
        when (card) {
            is GameShelfEntry -> card.entry.title.takeIf { section == MenuItem.GAMES }
            is ShelfEntry -> card.app.label.takeIf { section == MenuItem.APPS || section == MenuItem.GAMES && card.app.isGame }
            is VideoShelfEntry -> card.video.title.takeIf { section == MenuItem.YOUTUBE }
            is MediaShelfEntry -> when {
                section == MenuItem.MOVIES && card.item.kind == PlexKind.MOVIE -> card.item.title
                section == MenuItem.TV_SHOWS && card.item.kind == PlexKind.EPISODE ->
                    listOfNotNull(card.item.grandparentTitle, episodeNumbers(card.item).joinToString(" ")).joinToString(" · ")
                else -> null
            }
            else -> null
        }
    }.distinct().take(3)
    if (titles.isEmpty()) return
    Column(Modifier.width(290.dp).background(OverwatchColors.Deep).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Recent · ${section.label}", color = OverwatchColors.MenuIdle, fontSize = 12.sp)
        titles.forEach { Text(it, color = OverwatchColors.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
