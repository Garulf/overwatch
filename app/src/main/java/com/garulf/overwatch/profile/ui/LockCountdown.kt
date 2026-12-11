package com.garulf.overwatch.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.garulf.overwatch.profile.countDownLock

val LocalLockClock = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

@Composable
fun LockCountdownEffect(untilMs: Long?, onMessage: (String?) -> Unit) {
    val clock = LocalLockClock.current
    LaunchedEffect(untilMs) {
        if (untilMs != null) countDownLock(untilMs, clock) { onMessage(it).let { true } }
    }
}
