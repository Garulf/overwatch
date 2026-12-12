package com.garulf.overwatch.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Where a page's toast is drawn when the shell hosts toasts above its menu backdrop. */
@Stable
class ToastLayer {
    var message by mutableStateOf<String?>(null)
    var modifier: Modifier = Modifier
}

val LocalToastLayer = staticCompositionLocalOf<ToastLayer?> { null }
