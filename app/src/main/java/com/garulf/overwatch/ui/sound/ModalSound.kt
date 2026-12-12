package com.garulf.overwatch.ui.sound

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

@Composable
fun ModalSound() {
    val sounds = LocalUiSounds.current
    DisposableEffect(sounds) {
        sounds.play(UiSound.SHOW_MODAL)
        onDispose { sounds.play(UiSound.HIDE_MODAL) }
    }
}
