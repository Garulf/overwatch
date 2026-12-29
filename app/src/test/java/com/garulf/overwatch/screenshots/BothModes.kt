package com.garulf.overwatch.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextDark
import com.garulf.overwatch.next.theme.NextLight
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

/** Saves each picture of a Next page twice, on the dark palette and then on the light one. */
internal class BothModes(private val settle: () -> Unit, private val save: (String) -> Unit) {
    private var light by mutableStateOf(false)

    @Composable
    fun Page(content: @Composable () -> Unit) {
        val tokens = if (light) NextLight else NextDark
        CompositionLocalProvider(
            LocalNextTokens provides tokens,
            LocalAccent provides tokens.accent(OverwatchColors.Accent),
            content = content,
        )
    }

    fun capture(name: String) {
        save(name)
        light = true
        settle()
        save("$name-light")
        light = false
        settle()
    }
}
