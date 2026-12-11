package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.theme.OverwatchColors

enum class HostDot(val color: Color) {
    AWAKE(Color(0xFF59BF40)),
    STREAMING(OverwatchColors.Accent),
    IDLE(OverwatchColors.Muted),
}

const val WAKE_PC_LABEL = "Wake PC"
private const val SEPARATOR = " · "

fun hostDot(state: HostState): HostDot = when {
    state !is HostState.Awake || !state.paired -> HostDot.IDLE
    state.info.currentGame != null -> HostDot.STREAMING
    else -> HostDot.AWAKE
}

fun showsWakePill(state: HostState, canWake: Boolean): Boolean = state == HostState.Asleep && canWake

fun hostStripText(state: HostState, hostName: String?, titleOf: (String) -> String?): String {
    val name = hostName ?: NO_HOST_NAME
    val status = when (state) {
        HostState.NotSetUp -> return "No gaming PC set up"
        HostState.Checking -> "Checking..."
        HostState.Asleep -> "Asleep"
        HostState.Waking -> "Waking..."
        is HostState.Awake -> when {
            !state.paired -> "Not paired"
            else -> state.info.currentGame?.let(titleOf)?.let { "Streaming $it" } ?: "Awake"
        }
    }
    return "$name$SEPARATOR$status"
}

/** The host's compact status at the right end of the Games pill row: a dot, a short line and, while it sleeps, Wake PC. */
@Composable
fun HostStrip(
    state: HostState,
    hostName: String?,
    canWake: Boolean,
    titleOf: (String) -> String?,
    onWake: () -> Unit,
    modifier: Modifier = Modifier,
    wakeModifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(hostDot(state).color, CircleShape))
        Text(
            text = hostStripText(state, hostName, titleOf),
            color = OverwatchColors.Muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showsWakePill(state, canWake)) TabPill(label = WAKE_PC_LABEL, selected = false, onClick = onWake, modifier = wakeModifier)
    }
}
