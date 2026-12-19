package com.garulf.overwatch.ha

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal val LocalHomeAssistant = staticCompositionLocalOf<HomeAssistantRuntime?> { null }

internal data class SceneChoices(
    val scenes: List<SceneShortcut> = emptyList(),
    val status: String? = null,
    val pending: String? = null,
    val loading: Boolean = false,
    val retry: (() -> Unit)? = null,
)

@Composable
internal fun sceneChoices(session: HaSession?): SceneChoices {
    if (session == null) return SceneChoices()
    return key(session) { connectedSceneChoices(session) }
}

@Composable
private fun connectedSceneChoices(session: HaSession): SceneChoices {
    val state by session.state.collectAsStateWithLifecycle()
    LaunchedEffect(session) { session.refresh() }
    return remember(session, state) {
        val scenes = session.shortcuts(state)
        val status = when {
            state.loading -> "Loading scenes…"
            state.error != null -> state.error
            scenes.none { it.available } -> "No scenes available on this TV."
            else -> null
        }
        SceneChoices(scenes, status, state.pending, state.loading, if (state.error == null) null else session::retry)
    }
}
