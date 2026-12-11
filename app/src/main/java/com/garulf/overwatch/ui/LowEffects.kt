package com.garulf.overwatch.ui

import androidx.compose.runtime.compositionLocalOf

/** True when the owner has turned on low effects, so decorative animations are left out. */
val LocalLowEffects = compositionLocalOf { false }
