package com.garulf.overwatch.settings.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.profile.ui.PinEntry
import com.garulf.overwatch.sync.SetupScope
import com.garulf.overwatch.sync.lan.LanState
import com.garulf.overwatch.sync.lan.PAIR_WINDOW_MS
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

@Composable
internal fun TvPairingControls(
    lan: LanState,
    focusOnOpen: Boolean,
    open: () -> Unit,
    join: () -> Unit,
    close: () -> Unit,
    pair: (String, String) -> Unit,
    onSharingChange: (SetupScope) -> Unit = {},
) {
    val action = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (focusOnOpen) {
            withFrameNanos {}
            action.requestFocusIfAttached()
        }
    }
    SettingRow(
        title = "Pair another TV",
        subtitle = "Show a code so the other TV can choose what to sync, including PINs and sign-ins. " +
            "This TV's values take priority at first.",
        modifier = Modifier.focusRequester(action),
        onClick = open,
    )
    SettingRow("Enter a code", "Use the four digits shown on another TV on your home network.", onClick = join)
    if (!lan.pairingOpen) return
    val code = lan.hostCode
    if (code == null) {
        JoinTv(lan, close, pair)
        return
    }
    val sharing = lan.sharing
    SettingsDialog(
        title = "TV pairing code",
        onDismiss = close,
        buttons = { first -> DialogButton("Cancel", close, Modifier.focusRequester(first)) },
    ) {
        DialogText("On the other TV, open Paired TVs and select Enter a code.", last = true)
        Text(
            code, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            color = OverwatchColors.Text, fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 10.sp, textAlign = TextAlign.Center,
        )
        PairingTimer(lan.expiresAtMs)
        Spacer(Modifier.height(12.dp))
        if (lan.error != null) DialogText(lan.error)
        DialogText(
            when {
                lan.connecting -> "Checking code…"
                !sharing.profiles && !sharing.settings -> "Pair only. Nothing will sync."
                else -> "Choose what the other TV can sync."
            },
            last = true,
        )
        ToggleRow("Profiles, PINs, sign-ins and playback", on = sharing.profiles, enabled = !lan.connecting) {
            onSharingChange(sharing.copy(profiles = it))
        }
        ToggleRow("Launcher settings and integrations", on = sharing.settings, enabled = !lan.connecting) {
            onSharingChange(sharing.copy(settings = it))
        }
    }
}

@Composable
private fun PairingTimer(expiresAtMs: Long) {
    val now by produceState(SystemClock.elapsedRealtime(), expiresAtMs) {
        while (value < expiresAtMs) {
            delay(100L)
            value = SystemClock.elapsedRealtime()
        }
    }
    val remaining = ((expiresAtMs - now).toFloat() / PAIR_WINDOW_MS).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.weight(1f).height(5.dp).progressSemantics(remaining)
                .background(OverwatchColors.Card, CircleShape),
        ) {
            Spacer(Modifier.fillMaxWidth(remaining).fillMaxHeight().background(LocalAccent.current, CircleShape))
        }
        Text(expiresLine(expiresAtMs, now), color = OverwatchColors.MenuLabel, fontSize = 12.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun JoinTv(lan: LanState, close: () -> Unit, pair: (String, String) -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    val tv = lan.nearby.singleOrNull { it.id == selected } ?: lan.nearby.singleOrNull()
    when {
        lan.nearby.isEmpty() -> SettingsDialog(
            title = "Looking for TVs…",
            onDismiss = close,
            buttons = { first -> DialogButton("Cancel", close, Modifier.focusRequester(first)) },
        ) {
            DialogText(lan.error ?: "On the other TV, select Pair another TV. Both TVs need to be on the same home network.", last = true)
        }
        tv == null -> SettingsOverlay(close) {
            ChoiceModal(
                title = "Which TV is showing the code?",
                groups = listOf(lan.nearby.map { ModalRow(it.id, it.name) }),
                onChoose = { selected = it },
                onDismiss = close,
            )
        }
        else -> key(tv.id) {
            var error by remember(lan.error, lan.connecting) { mutableStateOf(lan.error) }
            SettingsDialogFrame("Pair with ${tv.name}", close) {
                PinEntry(
                    title = if (lan.connecting) "Checking code…" else "Enter the four digits shown on the other TV",
                    message = error,
                    enabled = !lan.connecting,
                    onComplete = { pair(tv.id, it) },
                    onClose = close,
                    keepDotsWhileDisabled = true,
                    onDigitTyped = { error = null },
                )
            }
        }
    }
}
