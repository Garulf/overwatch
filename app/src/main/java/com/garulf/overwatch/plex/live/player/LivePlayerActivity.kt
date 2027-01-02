package com.garulf.overwatch.plex.live.player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.next.live.LivePlayerScreen
import com.garulf.overwatch.plex.live.complete
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.pressInPlayer
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shelf.startedWithoutError
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.theme.color
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Opens the channel the container's live turn is on. */
internal fun Activity.startLivePlayer() = startedWithoutError { startActivity(Intent(this, LivePlayerActivity::class.java)) }

class LivePlayerActivity : ComponentActivity() {
    private val app get() = (application as OverwatchApp).container
    private var session: LiveSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val turn = app.liveTurn
        if (savedInstanceState != null || turn == null || !app.mayWatchLive(turn.profile)) {
            turn?.takeOpening()?.giveBack()
            finish()
            return
        }
        lifecycle.addObserver(app.openPlayers)
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        val guide = app.liveGuide(turn.profile)
        val watching = LiveSession(
            this, turn, guide, lifecycleScope, app.liveReleases, app.sleepTimer, app.watchTimer,
            favorites = app.liveFavorites(turn.profile).ids.value, exit = ::leave,
            onWatched = { channel -> app.liveHistory(turn.profile).watched(channel.id) },
            tune = { channel -> app.tuneLive(turn.profile, channel) },
        )
        session = watching
        watching.start()
        lifecycleScope.launch {
            combine(app.mediaViewer, app.liveAllowed) { _, _ -> app.mayWatchLive(turn.profile) }.collect { allowed -> if (!allowed) leave() }
        }
        setContent {
            val profiles by app.settingsStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
            val changeOnRest by remember { app.settingsStore.settings.map { it.liveChangeOnRest } }.collectAsStateWithLifecycle(initialValue = false)
            val accent = profiles.firstOrNull { it.id == turn.profile }?.accent?.color ?: OverwatchColors.Accent
            OverwatchTheme {
                CompositionLocalProvider(LocalAccent provides accent) {
                    WithInterfaceStyle(InterfaceStyle.NEXT) {
                        LivePlayerScreen(
                            watching, app.imageLoader, changeOnRest, ::leave,
                            complete = { programme -> app.plexRepository.complete(programme, turn.profile) },
                        )
                    }
                }
            }
        }
    }

    private fun stopWatching() {
        session?.close()
        session = null
    }

    private fun leave() {
        stopWatching()
        finish()
    }

    private val phonePress: (ProfileId, RemoteAction) -> Boolean = { profile, action ->
        hasWindowFocus() && !isFinishing && session?.profile == profile && app.mayWatchLive(profile) && pressInPlayer(action)
    }

    override fun onResume() {
        super.onResume()
        app.phoneAccess.playerPress = phonePress
        session?.uncover()
    }

    override fun onPause() {
        if (app.phoneAccess.playerPress === phonePress) app.phoneAccess.playerPress = null
        if (isFinishing) stopWatching() else session?.cover()
        super.onPause()
    }

    override fun onStop() {
        leave()
        super.onStop()
    }

    override fun onDestroy() {
        stopWatching()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val current = session ?: return super.dispatchKeyEvent(event)
        val action: () -> Unit = when (event.keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> ({ current.dial.step(1) })
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> ({ current.dial.step(-1) })
            KeyEvent.KEYCODE_MEDIA_PLAY -> ({ current.player.play() })
            KeyEvent.KEYCODE_MEDIA_PAUSE -> ({ current.player.pause() })
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> current::toggle
            KeyEvent.KEYCODE_MEDIA_STOP -> ::leave
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) action()
        return true
    }
}
