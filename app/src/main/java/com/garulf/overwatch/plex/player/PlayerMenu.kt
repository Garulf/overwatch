package com.garulf.overwatch.plex.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.next.player.NextPlayerColumn
import com.garulf.overwatch.next.player.NextPlayerPanels
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.power.BedtimeOptions
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.modal.MenuCheck
import com.garulf.overwatch.ui.modal.MenuRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

internal enum class PlayerMenu(val label: String) {
    AUDIO("Audio"), SUBTITLES("Subtitles"), QUALITY("Quality"), VERSION("Version"),
    CHAPTERS("Chapters"), SPEED("Speed"), BEDTIME("Bedtime"),
}

private class Option(val label: String, val selected: Boolean, val choose: () -> Unit)

private fun PlayerSession.options(menu: PlayerMenu): List<Option> = when (menu) {
    PlayerMenu.AUDIO -> part.tracks.filter { it.kind == StreamKind.AUDIO }.map {
        Option(it.label, it.id == selection.audio) { select(selection.copy(audio = it.id)) }
    }
    PlayerMenu.SUBTITLES -> listOf(
        Option("Off", selection.subtitles == 0L) { select(selection.copy(subtitles = 0L)) },
    ) + part.tracks.filter { it.kind == StreamKind.SUBTITLE }.map {
        Option(it.label, it.id == selection.subtitles) { select(selection.copy(subtitles = it.id)) }
    }
    PlayerMenu.QUALITY -> Quality.entries.map {
        Option(it.label, quality == it) { changeQuality(it) }
    }
    PlayerMenu.VERSION -> media.versions.map {
        Option(it.label, version == it) { changeVersion(it) }
    }
    PlayerMenu.CHAPTERS -> {
        val current = media.chapters.lastOrNull { it.startMs <= position }
        media.chapters.map {
            Option("${playbackTime(it.startMs)}   ${it.title}", it == current) { seek(it.startMs) }
        }
    }
    PlayerMenu.SPEED -> listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map {
        Option(if (it == 1f) "Normal" else "$it×", it == speed) { changeSpeed(it) }
    }
    PlayerMenu.BEDTIME -> if (media.item.kind == PlexKind.EPISODE || next != null) {
        val stopLabel = if (media.item.kind == PlexKind.EPISODE) "Stop after this episode" else "Stop after this movie"
        listOf(Option(stopLabel, stopAfterEpisode, ::toggleStopAfterEpisode))
    } else emptyList()
}

internal fun PlayerSession.menus() = PlayerMenu.entries.filter { menu ->
    when (menu) {
        PlayerMenu.AUDIO -> part.tracks.any { it.kind == StreamKind.AUDIO }
        PlayerMenu.SUBTITLES -> part.tracks.any { it.kind == StreamKind.SUBTITLE }
        PlayerMenu.VERSION -> media.versions.size > 1
        PlayerMenu.CHAPTERS -> media.chapters.isNotEmpty()
        else -> true
    }
}

@Composable
internal fun OptionsPanel(session: PlayerSession, menu: PlayerMenu, close: () -> Unit) {
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        val columns = if (menu.isStream) session.menus().filter { it.isStream } else listOf(menu)
        if (columns.isEmpty()) {
            LaunchedEffect(Unit) { close() }
            return
        }
        NextPlayerPanels {
            columns.forEach { column ->
                NextPlayerColumn(column.label) { Options(session, column, column == columns.first(), close) }
            }
        }
    } else {
        PanelFrame(menu.label) { Options(session, menu, true, close) }
    }
}

internal val PlayerMenu.isStream get() = this == PlayerMenu.AUDIO || this == PlayerMenu.SUBTITLES

@Composable
private fun Options(session: PlayerSession, menu: PlayerMenu, initialFocus: Boolean, close: () -> Unit) {
    val options = remember(menu, session.part) { session.options(menu) }
    val selected = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    val focus = remember { FocusRequester() }
    LaunchedEffect(menu, options, initialFocus) {
        if (!initialFocus) return@LaunchedEffect
        if (options.isNotEmpty()) focus.requestFocusIfAttached()
        else if (menu != PlayerMenu.BEDTIME) close()
    }
    options.forEachIndexed { index, option ->
        MenuRow(
            label = option.label,
            check = if (option.selected) MenuCheck.CHECKED else MenuCheck.UNCHECKED,
            modifier = if (index == selected) Modifier.focusRequester(focus) else Modifier,
            onClick = {
                option.choose()
                close()
            },
        )
    }
    if (menu == PlayerMenu.BEDTIME) {
        BedtimeOptions(session.sleepTimer, session.profile, close, requestFocus = options.isEmpty())
    }
}

@Composable
private fun PanelFrame(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.width(340.dp).fillMaxHeight().background(OverwatchColors.Deep).padding(26.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(bottom = 16.dp))
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp), content = rows)
        }
    }
}
