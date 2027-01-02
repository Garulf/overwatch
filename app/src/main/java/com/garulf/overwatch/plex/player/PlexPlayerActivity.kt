package com.garulf.overwatch.plex.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.companion.PlaybackCommand
import com.garulf.overwatch.plex.play.HandoffResult
import com.garulf.overwatch.plex.play.PlayOption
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val PROFILE = "profile"
private const val SERVER = "server"
private const val RATING_KEY = "ratingKey"
private const val FROM_START = "fromStart"
private const val POSITION = "positionMs"

internal fun Activity.startPlexPlayer(item: PlexItem, option: PlayOption, profile: ProfileId, machine: String) =
    startedWithoutError {
        startActivity(plexPlayerIntent(item.ratingKey, option == PlayOption.FROM_START, profile, machine))
    }

/** Plays [episodes] back to back in the given order, as a one-show channel. */
internal fun Activity.startPlexShuffle(episodes: LongArray, profile: ProfileId, machine: String) =
    episodes.isNotEmpty() && startedWithoutError {
        startActivity(
            plexPlayerIntent(episodes.first().toString(), true, profile, machine)
                .putExtra(PROGRAMS, episodes)
                .putExtra(SERIES, false)
                .putExtra(SPOTS, longArrayOf()),
        )
    }

internal fun Context.plexPlayerIntent(
    ratingKey: String,
    fromStart: Boolean,
    profile: ProfileId,
    machine: String,
    positionMs: Long? = null,
): Intent = Intent(this, PlexPlayerActivity::class.java)
    .putExtra(PROFILE, profile.value)
    .putExtra(SERVER, machine)
    .putExtra(RATING_KEY, ratingKey)
    .putExtra(FROM_START, fromStart)
    .putExtra(POSITION, positionMs ?: -1L)

class PlexPlayerActivity : ComponentActivity() {
    private val app get() = (application as OverwatchApp).container
    private val library get() = app.plexRepository
    private lateinit var viewer: PlexViewer
    private lateinit var key: String
    private var queuedItem: PlexItem? = null
    private var fromStart = false
    private var startAt: Long? = null
    private var loading: Job? = null
    private var session by mutableStateOf<PlayerSession?>(null)
    private var error by mutableStateOf<String?>(null)
    private var stopped = false
    private val channel by lazy { intent.channel() }
    private var tune = true
    private val suggestions = object : PlayerLibrary {
        override val queues get() = channel == null

        override fun extras(item: PlexItem) = library.extrasFor(item, viewer.profile)

        override suspend fun play(item: PlexItem): Boolean {
            open(library.playable(item, viewer.profile) ?: return false)
            return true
        }

        override suspend fun playNext(item: PlexItem): Boolean {
            val title = library.playable(item, viewer.profile) ?: return false
            app.tonight.add(viewer, title, first = true)
            session?.next = title
            return true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profile = intent.getStringExtra(PROFILE)?.let(::ProfileId)
        val ratingKey = intent.getStringExtra(RATING_KEY)
        if (savedInstanceState != null || profile == null || ratingKey.isNullOrEmpty()) {
            finish()
            return
        }
        lifecycle.addObserver(app.openPlayers)
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        key = ratingKey
        fromStart = intent.getBooleanExtra(FROM_START, false)
        startAt = intent.getLongExtra(POSITION, -1L).takeIf { it >= 0L }
        lifecycleScope.launch {
            combine(app.mediaViewer, library.viewer(profile)) { active, linked ->
                linked?.takeIf { active == profile && it.server == intent.getStringExtra(SERVER) }
            }.distinctUntilChanged().collect { current ->
                when {
                    current == null || (::viewer.isInitialized && current != viewer) -> exitPlayer()
                    !stopped -> {
                        viewer = current
                        load()
                    }
                }
            }
        }
        setContent {
            val rows by androidx.compose.runtime.remember(profile) { app.homeRows.observe(profile) }
                .collectAsStateWithLifecycle(initialValue = null)
            val profiles by app.settingsStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
            val accent = profiles.firstOrNull { it.id == profile }?.accent?.color ?: OverwatchColors.Accent
            val style by androidx.compose.runtime.remember { app.settingsStore.settings.map { it.display.interfaceStyle } }
                .collectAsStateWithLifecycle(initialValue = InterfaceStyle.BIG_PICTURE)
            OverwatchTheme {
                CompositionLocalProvider(
                    LocalAccent provides accent,
                    com.garulf.overwatch.home.band.LocalLayout provides (rows?.layout ?: com.garulf.overwatch.home.band.PersonalLayout(hideSpoilers = true)),
                ) {
                    WithInterfaceStyle(style) {
                        PlayerScreen(session, error, { load() }, ::next, ::openExternal, ::exitPlayer, app.imageLoader, suggestions)
                    }
                }
            }
        }
    }

    private fun load(advancing: Boolean = false) {
        if (stopped) return
        loading?.cancel()
        session?.close(advancing)
        session = null
        error = null
        loading = lifecycleScope.launch {
            app.playbackSync.awaitStop()
            val station = channel
            if (station != null && tune) {
                val id = station.advance()?.toString()
                val selected = if (station.series && id != null) {
                    library.browse(viewer) { server ->
                        val season = server.children(id).filter { it.kind == PlexKind.SEASON }.randomOrNull()
                        season?.let { server.children(it.ratingKey).filter { ep -> ep.kind == PlexKind.EPISODE }.randomOrNull()?.ratingKey }
                    }
                } else id
                if (selected == null) {
                    error = "Couldn’t tune in. Retry for another title."
                    return@launch
                }
                key = selected
                tune = false
            }
            val media = library.playback(key, viewer)
            if (media == null) {
                error = "Couldn't open this video on your Plex server."
                return@launch
            }
            val current = lifecycle.withResumed {
                PlayerSession(
                    this@PlexPlayerActivity, media, app.playbackSync, lifecycleScope, app.appScope,
                    app.builtInPlayer, viewer.profile,
                    advanceChannel = if (station != null) ::next else null,
                    sleepTimer = app.sleepTimer, watchTimer = app.watchTimer, exit = ::exitPlayer,
                ).also {
                    session = it
                    it.start(fromStart, startAt)
                }
            }
            if (station == null) {
                app.tonight.remove(viewer, media.item.ratingKey)
                current.next = app.tonight.items(viewer).firstOrNull()
                if (current.next == null && media.item.kind == PlexKind.EPISODE) {
                    val following = library.nextEpisode(media.item, viewer)
                    if (current.next == null) current.next = following
                }
            }
        }
    }

    private fun next() {
        if (channel != null) {
            tune = true
            queuedItem = null
            fromStart = intent.getBooleanExtra(FROM_START, false)
            load()
            return
        }
        open(session?.next ?: return)
    }

    private fun open(item: PlexItem) {
        queuedItem = item
        key = item.ratingKey
        fromStart = false
        startAt = null
        load(advancing = true)
    }

    private fun openExternal() {
        lifecycleScope.launch {
            val item = session?.media?.item ?: queuedItem ?: library.item(key, viewer.profile).first()
            if (item != null && app.plexHandoff.open(item, PlayOption.PLEX_APP, viewer.profile) == HandoffResult.Started) {
                exitPlayer()
            } else error = "Couldn't open the Plex app on this TV."
        }
    }

    private fun releasePlayer() {
        stopped = true
        loading?.cancel()
        session?.close()
        session = null
    }

    private fun exitPlayer() {
        releasePlayer()
        finish()
    }

    private val phonePress: (ProfileId, RemoteAction) -> Boolean = ::pressButton

    override fun onResume() {
        super.onResume()
        app.plexCompanion.resume(this)
        app.phoneAccess.playerPress = phonePress
    }

    private fun pressButton(profile: ProfileId, action: RemoteAction): Boolean {
        if (!hasWindowFocus() || isFinishing || !::viewer.isInitialized || viewer.profile != profile ||
            app.mediaViewer.value != profile || session == null
        ) return false
        return pressInPlayer(action)
    }

    internal fun control(expected: PlexViewer, command: PlaybackCommand): Boolean {
        if (stopped || !::viewer.isInitialized || viewer != expected) return false
        val current = session ?: return false
        when (command) {
            is PlaybackCommand.Open -> return false
            is PlaybackCommand.Seek -> current.seek(command.offset)
            PlaybackCommand.Action.PLAY -> current.player.play()
            PlaybackCommand.Action.PAUSE -> current.player.pause()
            PlaybackCommand.Action.FORWARD -> current.seek(current.position + 30_000L)
            PlaybackCommand.Action.BACK -> current.seek(current.position - 10_000L)
            PlaybackCommand.Action.PREVIOUS -> current.seek(0)
            PlaybackCommand.Action.NEXT -> next()
            PlaybackCommand.Action.STOP -> exitPlayer()
        }
        return true
    }

    override fun onPause() {
        app.plexCompanion.pause(this)
        if (app.phoneAccess.playerPress === phonePress) app.phoneAccess.playerPress = null
        if (isFinishing) releasePlayer() else session?.player?.pause()
        super.onPause()
    }

    override fun onStop() {
        if (!stopped) exitPlayer()
        super.onStop()
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val current = session
        if (current == null || current.failed || current.ended) return super.dispatchKeyEvent(event)
        val action: () -> Unit = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> ({ current.player.play() })
            KeyEvent.KEYCODE_MEDIA_PAUSE -> ({ current.player.pause() })
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> ({ current.player.playWhenReady = !current.player.playWhenReady })
            KeyEvent.KEYCODE_MEDIA_REWIND -> ({ current.seek(current.position - 10_000L) })
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> ({ current.seek(current.position + 30_000L) })
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> ({ current.seek(0) })
            KeyEvent.KEYCODE_MEDIA_NEXT -> ::next
            KeyEvent.KEYCODE_MEDIA_STOP -> ::exitPlayer
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) action()
        return true
    }
}
