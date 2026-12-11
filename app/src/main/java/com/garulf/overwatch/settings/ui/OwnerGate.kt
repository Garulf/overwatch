package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.WRONG_PIN_MESSAGE
import com.garulf.overwatch.profile.lockMessage
import com.garulf.overwatch.profile.ui.LocalLockClock
import com.garulf.overwatch.profile.ui.LockCountdownEffect
import com.garulf.overwatch.profile.ui.PinEntry
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.launch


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
    var message by remember { mutableStateOf<String?>(null) }
    var lockedUntil by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    val clock = LocalLockClock.current
    LockCountdownEffect(lockedUntil) { message = it }

    fun submit(pin: String) {
        busy = true
        scope.launch {
            val result = check(pin)
            busy = false
            when (result) {
                PinCheck.Ok -> onUnlocked()
                PinCheck.Wrong -> {
                    lockedUntil = null
                    message = WRONG_PIN_MESSAGE
                }
                is PinCheck.Locked -> {
                    lockedUntil = result.untilMs
                    message = lockMessage(result.untilMs, clock())
                }
            }
        }
    }

    PinEntry(
        title = "Enter $ownerName's PIN",
        message = message,
        enabled = !busy,
        onComplete = ::submit,
        onClose = onClose,
        keepDotsWhileDisabled = true,
        onDigitTyped = {
            lockedUntil = null
            message = null
        },
    )
}
