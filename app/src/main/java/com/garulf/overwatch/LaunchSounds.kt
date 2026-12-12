package com.garulf.overwatch

import com.garulf.overwatch.games.play.GameIntentStarter
import com.garulf.overwatch.plex.play.UriStarter
import com.garulf.overwatch.shelf.IntentStarter
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.play.VideoStarter

class LaunchSounds(
    private val play: (UiSound) -> Unit,
    private val isMainThread: () -> Boolean,
    private val post: (() -> Unit) -> Unit,
) {
    fun wrap(inner: IntentStarter) = IntentStarter { launched(inner.start(it)) }

    fun wrap(inner: GameIntentStarter) = GameIntentStarter { launched(inner.start(it)) }

    fun wrap(inner: UriStarter) = UriStarter { uri, packageName -> launched(inner.start(uri, packageName)) }

    fun wrap(inner: VideoStarter) = VideoStarter { url -> inner.start(url).also { launched(it != VideoStart.NONE) } }

    private fun launched(started: Boolean): Boolean = started.also {
        if (!it) return@also
        val launch = { play(UiSound.LAUNCH_GAME) }
        if (isMainThread()) launch() else post(launch)
    }
}
