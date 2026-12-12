package com.garulf.overwatch.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.garulf.overwatch.ui.footer.Footer
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.ProvideFooterHost

/** Draws [content] under the global footer the way the shell does, so renders show the hints it would. */
@Composable
internal fun WithFooter(content: @Composable () -> Unit) {
    ProvideFooterHost {
        Box(Modifier.fillMaxSize()) {
            FooterScreenHints(emptyList(), content = content)
            Footer(Modifier.align(Alignment.BottomCenter))
        }
    }
}
