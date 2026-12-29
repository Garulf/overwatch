package com.garulf.overwatch.next.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.tv.material3.LocalTextStyle
import com.garulf.overwatch.next.theme.NextTheme
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.LocalFooterHost
import com.garulf.overwatch.ui.interfaceStyle

/** A full-screen Next page. The button hints along the bottom belong to the other interface. */
@Composable
internal fun NextScreen(content: @Composable () -> Unit) {
    NextTheme {
        CompositionLocalProvider(LocalFooterHost provides null, LocalTextStyle provides NextType.typeface) {
            FooterScreenHints(emptyList(), content = content)
        }
    }
}

/** Dresses [content] that both interfaces share for whichever one is in use. */
@Composable
internal fun InInterfaceStyle(content: @Composable () -> Unit) {
    if (interfaceStyle() == InterfaceStyle.NEXT) NextScreen(content) else content()
}
