package com.garulf.overwatch.quick

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.garulf.overwatch.ha.HaSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive

private const val REFRESH_MS = 5_000L

@Composable
internal fun HomeAssistantContent(session: HaSession, onExitToRail: () -> Unit) = key(session) {
    val state by session.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(session, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                session.refresh()
                session.state.first { it.error == null && !it.loading }
                delay(REFRESH_MS)
            }
        }
    }

    var back by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = back != null) { back?.invoke() }
    }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val handle = back ?: return@onPreviewKeyEvent false
            if (event.key != Key.Back) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyUp) handle()
            true
        },
    ) {
        HomeAssistantTab(
            state = state,
            onCommand = session::command,
            onRetry = session::retry,
            onBackHandler = remember { { handler: (() -> Unit)? -> back = handler } },
            onExitToRail = onExitToRail,
        )
    }
}
