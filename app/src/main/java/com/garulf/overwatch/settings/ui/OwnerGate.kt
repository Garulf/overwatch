package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.lockMessage
import com.garulf.overwatch.profile.ui.PinPad
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.launch

private const val PIN_LENGTH = 4

@Composable
internal fun OwnerGatePane(ownerName: String, check: suspend (String) -> PinCheck, onUnlocked: () -> Unit) {
    var entering by remember { mutableStateOf(false) }
    var refocusRow by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    LaunchedEffect(refocusRow) {
        if (!refocusRow) return@LaunchedEffect
        withFrameNanos {}
        row.requestFocusIfAttached()
        refocusRow = false
    }
    if (!entering) {
        SettingRow(
            title = "Ask the owner to unlock",
            subtitle = "$ownerName's PIN unlocks these settings until you leave Settings.",
            onClick = { entering = true },
            modifier = Modifier.focusRequester(row),
        )
        return
    }
    OwnerPinEntry(ownerName, check, onUnlocked, onClose = {
        entering = false
        refocusRow = true
    })
}

@Composable
private fun OwnerPinEntry(ownerName: String, check: suspend (String) -> PinCheck, onUnlocked: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val typed = remember { StringBuilder() }
    var filled by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        val pin = typed.toString()
        busy = true
        scope.launch {
            val result = check(pin)
            typed.clear()
            filled = 0
            busy = false
            when (result) {
                PinCheck.Ok -> onUnlocked()
                PinCheck.Wrong -> message = "Wrong PIN."
                is PinCheck.Locked -> message = lockMessage(result.untilMs, System.currentTimeMillis())
            }
        }
    }

    BackHandler(enabled = !busy, onBack = onClose)
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        PinPad(
            title = "Enter $ownerName's PIN",
            filled = filled,
            message = message,
            enabled = !busy,
            onDigit = { digit ->
                if (typed.length < PIN_LENGTH) {
                    typed.append(digit)
                    filled = typed.length
                    message = null
                    if (typed.length == PIN_LENGTH) submit()
                }
            },
            onDelete = {
                if (typed.isNotEmpty()) {
                    typed.setLength(typed.length - 1)
                    filled = typed.length
                }
            },
        )
    }
}
