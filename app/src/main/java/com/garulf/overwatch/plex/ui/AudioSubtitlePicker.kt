package com.garulf.overwatch.plex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.modal.MenuCheck
import com.garulf.overwatch.ui.modal.MenuRow
import com.garulf.overwatch.ui.modal.MenuScrim
import com.garulf.overwatch.ui.modal.MenuTitle
import com.garulf.overwatch.ui.modal.menuFade
import com.garulf.overwatch.ui.modal.menuPosition
import com.garulf.overwatch.ui.modal.menuRowsMaxHeight
import com.garulf.overwatch.ui.modal.menuShadow
import com.garulf.overwatch.ui.modal.menuWidth
import com.garulf.overwatch.ui.modal.noIntrinsicWidth
import com.garulf.overwatch.ui.modal.rememberMenuFade
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.modal.RegisterModal

const val OFF_SUBTITLE_ID = 0L

fun subtitleOptions(subtitles: List<PlexStream>): List<Pair<Long?, String>> =
    listOf<Pair<Long?, String>>(OFF_SUBTITLE_ID to "Off") + subtitles.map { it.id to it.label }

fun selectedSubtitleId(subtitles: List<PlexStream>): Long = subtitles.firstOrNull { it.selected }?.id ?: OFF_SUBTITLE_ID

fun selectedAudioId(audio: List<PlexStream>): Long? = (audio.firstOrNull { it.selected } ?: audio.firstOrNull())?.id

private val MenuSpacing = 24.dp
private const val PAIR_WIDTH_FRACTION = 0.7f

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AudioSubtitlePicker(
    streams: List<PlexStream>,
    onChoose: (audio: Long?, subtitle: Long?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val audio = streams.filter { it.kind == StreamKind.AUDIO }
    val subtitles = streams.filter { it.kind == StreamKind.SUBTITLE }
    val currentAudio = selectedAudioId(audio)
    val currentSubtitle = selectedSubtitleId(subtitles)
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstRow.requestFocusIfAttached() }
    BackHandler(onBack = onClose)
    ModalSound()
    RegisterModal()
    val fade = rememberMenuFade()
    val screenWidth = launcherScreenSize().width.value
    val menuFraction = (PAIR_WIDTH_FRACTION * screenWidth - MenuSpacing.value) / (2 * screenWidth)

    Box(modifier.fillMaxSize().background(MenuScrim), contentAlignment = Alignment.Center) {
        Row(
            Modifier.menuPosition().menuFade(fade)
                .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(MenuSpacing),
        ) {
            StreamMenu(
                title = "Audio",
                options = audio.map { it.id to it.label },
                selected = currentAudio,
                onChoose = { onChoose(it, currentSubtitle); onClose() },
                widthFraction = menuFraction,
                firstRow = firstRow,
            )
            StreamMenu(
                title = "Subtitles",
                options = subtitleOptions(subtitles),
                selected = currentSubtitle,
                onChoose = { onChoose(currentAudio, it); onClose() },
                widthFraction = menuFraction,
                firstRow = null,
            )
        }
    }
}

@Composable
private fun StreamMenu(
    title: String,
    options: List<Pair<Long?, String>>,
    selected: Long?,
    onChoose: (Long?) -> Unit,
    widthFraction: Float,
    firstRow: FocusRequester?,
) {
    Column(Modifier.menuWidth(widthFraction)) {
        MenuTitle(title, Modifier.noIntrinsicWidth().fillMaxWidth())
        val opening = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
        Column(Modifier.fillMaxWidth().menuShadow().menuRowsMaxHeight().verticalScroll(rememberScrollState())) {
            options.forEachIndexed { index, (id, label) ->
                val requester = if (index == opening && firstRow != null) Modifier.focusRequester(firstRow) else Modifier
                MenuRow(
                    label,
                    onClick = { onChoose(id) },
                    check = if (id == selected) MenuCheck.CHECKED else MenuCheck.UNCHECKED,
                    modifier = requester.testTag("${title.lowercase()}-row-${id}"),
                )
            }
        }
    }
}
