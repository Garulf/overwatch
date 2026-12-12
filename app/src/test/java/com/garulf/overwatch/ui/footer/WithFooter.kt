package com.garulf.overwatch.ui.footer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.garulf.overwatch.ui.theme.OverwatchColors

/** Draws [content] under the global footer the way the shell does, so tests and renders see the hints it would. */
@Composable
internal fun WithFooter(content: @Composable () -> Unit) {
    ProvideFooterHost {
        Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
            FooterScreenHints(emptyList()) {
                Box(Modifier.fillMaxSize().padding(bottom = FOOTER_HEIGHT)) { content() }
            }
            Footer(Modifier.align(Alignment.BottomCenter))
        }
    }
}
