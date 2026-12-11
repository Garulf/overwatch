package com.garulf.overwatch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** Counts recompositions of named scopes in tests; it is null in the app, so the probe costs one local read. */
val LocalRecomposeProbe = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Reports [name] each time the calling scope recomposes. It must not skip, so it does not restart on its own. */
@Composable
@NonRestartableComposable
fun RecomposeProbe(name: String) {
    val probe = LocalRecomposeProbe.current ?: return
    SideEffect { probe(name) }
}
