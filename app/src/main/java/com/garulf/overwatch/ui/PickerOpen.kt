package com.garulf.overwatch.ui

import androidx.compose.runtime.compositionLocalOf

/** True while the "Who's watching?" picker is drawn over the page, so page-level overlays must get out of its way. */
val LocalProfilePickerOpen = compositionLocalOf { false }
