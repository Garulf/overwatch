package com.garulf.overwatch.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.profile.AccentColor

val LocalAccent = compositionLocalOf { OverwatchColors.Accent }

val AccentColor.color: Color get() = Color(argb)
