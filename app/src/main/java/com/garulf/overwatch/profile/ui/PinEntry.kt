package com.garulf.overwatch.profile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PinEntry(
    title: String,
    message: String?,
    enabled: Boolean,
    onComplete: (String) -> Unit,
    onClose: () -> Unit,
    keepDotsWhileDisabled: Boolean = false,
    onDigitTyped: () -> Unit = {},
) {
    val typed = remember { StringBuilder() }
    var filled by remember { mutableIntStateOf(0) }
    LaunchedEffect(enabled) { if (enabled) filled = typed.length }
    BackHandler(enabled = enabled, onBack = onClose)
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        PinPad(
            title = title,
            filled = filled,
            message = message,
            enabled = enabled,
            onDigit = { digit ->
                if (typed.length < PIN_LENGTH) {
                    typed.append(digit)
                    filled = typed.length
                    onDigitTyped()
                    if (typed.length == PIN_LENGTH) {
                        val pin = typed.toString()
                        typed.setLength(0)
                        if (!keepDotsWhileDisabled) filled = 0
                        onComplete(pin)
                    }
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
