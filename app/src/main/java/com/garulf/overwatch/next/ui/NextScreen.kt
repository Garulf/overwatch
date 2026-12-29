package com.garulf.overwatch.next.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.garulf.overwatch.next.theme.NextTheme
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.LocalFooterHost

/** A full-screen Next page. The button hints along the bottom belong to the other interface. */
@Composable
internal fun NextScreen(content: @Composable () -> Unit) {
    NextTheme {
        CompositionLocalProvider(LocalFooterHost provides null) {
            FooterScreenHints(emptyList(), content = content)
        }
    }
}
