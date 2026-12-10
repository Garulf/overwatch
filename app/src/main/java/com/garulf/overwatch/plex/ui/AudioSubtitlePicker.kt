package com.garulf.overwatch.plex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.ui.modal.RowFocusFill
import com.garulf.overwatch.ui.modal.RowFocusText
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val PanelFill = Color(0xFF1F252C)
private val PanelBorder = OverwatchColors.Segment

const val OFF_SUBTITLE_ID = 0L

fun subtitleOptions(subtitles: List<PlexStream>): List<Pair<Long?, String>> =
    listOf<Pair<Long?, String>>(OFF_SUBTITLE_ID to "Off") + subtitles.map { it.id to it.label }

fun selectedSubtitleId(subtitles: List<PlexStream>): Long = subtitles.firstOrNull { it.selected }?.id ?: OFF_SUBTITLE_ID

fun selectedAudioId(audio: List<PlexStream>): Long? = (audio.firstOrNull { it.selected } ?: audio.firstOrNull())?.id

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

    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Row(
            Modifier.background(PanelFill).border(1.dp, PanelBorder).padding(16.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            StreamColumn(
                title = "AUDIO",
                options = audio.map { it.id to it.label },
                selected = currentAudio,
                onChoose = { onChoose(it, currentSubtitle); onClose() },
                firstRow = firstRow,
            )
            StreamColumn(
                title = "SUBTITLES",
                options = subtitleOptions(subtitles),
                selected = currentSubtitle,
                onChoose = { onChoose(currentAudio, it); onClose() },
                firstRow = null,
            )
        }
    }
}

@Composable
private fun StreamColumn(
    title: String,
    options: List<Pair<Long?, String>>,
    selected: Long?,
    onChoose: (Long?) -> Unit,
    firstRow: FocusRequester?,
) {
    Column(Modifier.width(220.dp)) {
        Text(title, color = OverwatchColors.Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
        options.forEachIndexed { index, (id, label) ->
            val requester = if (index == 0 && firstRow != null) Modifier.focusRequester(firstRow) else Modifier
            StreamRow(label, checked = id == selected, onClick = { onChoose(id) }, modifier = requester.testTag("${title.lowercase()}-row-${id}"))
        }
    }
}

@Composable
private fun StreamRow(label: String, checked: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) RowFocusText else OverwatchColors.Soft
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) RowFocusFill else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (checked) "✓" else "", color = color, fontSize = 11.sp, modifier = Modifier.width(12.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
