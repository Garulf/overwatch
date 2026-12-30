package com.garulf.overwatch.sync.media

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.garulf.overwatch.notify.OverwatchNotificationListener
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.plex.player.BuiltInControls
import com.garulf.overwatch.plex.player.BuiltInPlayer
import com.garulf.overwatch.plex.player.plexPlayerIntent
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.youtube.watchUrl

private val watchLink = Regex("https://(?:(?:www\\.|m\\.)?youtube\\.com/watch\\?v=|youtu\\.be/)([A-Za-z0-9_-]{11})(?:[?&].*)?")

internal fun youtubeMediaId(value: String?): String? =
    value?.takeIf(youtubeId::matches) ?: watchLink.matchEntire(value.orEmpty())?.groupValues?.get(1)

private fun PlaybackState?.action(action: Long) = this != null && actions and action != 0L

private fun PlaybackState?.status() = when (this?.state) {
    PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE -> PlayerState.STOPPED
    PlaybackState.STATE_PLAYING -> PlayerState.PLAYING
    PlaybackState.STATE_PAUSED -> PlayerState.PAUSED
    PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> PlayerState.BUFFERING
    else -> PlayerState.OTHER
}

private fun PlaybackState.positionMs(durationMs: Long?): Long? {
    if (position < 0L) return null
    val elapsed = if (status() == PlayerState.PLAYING && lastPositionUpdateTime > 0) {
        (SystemClock.elapsedRealtime() - lastPositionUpdateTime).coerceAtLeast(0)
    } else 0
    return (position + (elapsed * playbackSpeed).toLong()).coerceIn(0L, durationMs ?: Long.MAX_VALUE)
}

private fun localSession(controller: MediaController) =
    controller.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL

private val builtInPlayer = LocalPlayer(BUILT_IN_PLEX, "Overwatch")

private data class PlayerInfo(val label: String, val signer: String, val service: ComponentName?)
private class Watch(val controller: MediaController, val callback: MediaController.Callback)

internal class AndroidPlayers(
    private val context: Context,
    private val viewerReady: (String) -> Boolean,
    private val builtIn: BuiltInPlayer,
    private val builtInTarget: () -> Boolean,
) : Players {
    private val manager = requireNotNull(context.getSystemService(MediaSessionManager::class.java))
    private val notification = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val component = ComponentName(context, OverwatchNotificationListener::class.java)
    private val packages = context.packageManager
    private val handler = Handler(Looper.getMainLooper())
    private val watched = mutableMapOf<MediaSession.Token, Watch>()
    private val known = mutableMapOf<String, PlayerInfo>()
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var monitoring = false
    private var browser: MediaBrowser? = null
    private var expected: MediaSession.Token? = null
    var plex: PlexPlayback? = null
    var viewer: String? = null
    var external = false
    var refresh: () -> Unit = {}
    var interrupted: (Any) -> Unit = {}

    fun listen(enable: Boolean) {
        monitoring = enable
        if (!enable) {
            listener?.let { runCatching { manager.removeOnActiveSessionsChangedListener(it) } }
            listener = null
            watched.keys.toList().forEach(::unwatch)
            known.clear()
            plex?.reset()
            return
        }
        if (listener != null) return
        val updates = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
        try {
            manager.addOnActiveSessionsChangedListener(updates, component, handler)
            listener = updates
        } catch (_: RuntimeException) {
            listener = null
        }
    }

    private fun unwatch(token: MediaSession.Token) {
        val watch = watched.remove(token) ?: return
        runCatching { watch.controller.unregisterCallback(watch.callback) }
        interrupted(token)
    }

    private fun watch(controller: MediaController) {
        val token = controller.sessionToken
        if (token in watched) return
        val callback = object : MediaController.Callback() {
            private fun current() = watched[token]?.callback === this
            private var queueId = controller.playbackState?.activeQueueItemId
            private var itemId = controller.metadata?.description?.mediaId

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                if (!current()) return
                if (queueId != state?.activeQueueItemId ||
                    state.status() !in listOf(PlayerState.PLAYING, PlayerState.PAUSED)
                ) interrupted(token)
                queueId = state?.activeQueueItemId
                refresh()
            }

            override fun onSessionDestroyed() {
                if (!current()) return
                unwatch(token)
                refresh()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                if (!current()) return
                if (itemId != metadata?.description?.mediaId) interrupted(token)
                itemId = metadata?.description?.mediaId
                refresh()
            }

            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                if (!current()) return
                if (info.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) interrupted(token)
                refresh()
            }
        }
        controller.registerCallback(callback, handler)
        watched[token] = Watch(controller, callback)
    }

    override fun canControl(viewer: String) = runCatching {
        this.viewer == viewer && viewerReady(viewer)
    }.getOrDefault(false)

    private fun ownSigner() = info(context.packageName)?.signer

    private fun builtInSession(person: String): Playback? {
        val state = builtIn.current.value ?: return null
        return builtInPlayback(state, person, plex?.viewerFor(person), ownSigner() ?: return null)
    }

    override fun sessions(): List<Playback>? = runCatching {
        val person = viewer?.takeIf(::canControl) ?: return null
        val own = listOfNotNull(builtInSession(person))
        if (!external || !notification.isNotificationListenerAccessGranted(component)) return own
        val controllers = manager.getActiveSessions(component)
            .filter { localSession(it) && it.packageName != context.packageName }
        if (listener != null) {
            val tokens = controllers.map { it.sessionToken }.toSet()
            (watched.keys - tokens).forEach(::unwatch)
            controllers.forEach(::watch)
        }
        own + controllers.map(::read)
    }.getOrNull()

    private fun read(controller: MediaController): Playback {
        val state = controller.playbackState
        val metadata = controller.metadata
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }
        val position = state?.positionMs(duration)
        val track = if (metadata != null && state?.status() != PlayerState.STOPPED) {
            track(controller, metadata, position, duration)?.takeIf { it.valid() }
        } else null
        return Playback(
            controller.sessionToken, track, state.status(), position,
            state.action(PlaybackState.ACTION_SEEK_TO), state.action(PlaybackState.ACTION_STOP),
            state?.playbackSpeed ?: 0f,
        )
    }

    private fun track(
        controller: MediaController,
        metadata: MediaMetadata,
        position: Long?,
        duration: Long?,
    ): Track? {
        val pkg = controller.packageName
        val player = info(pkg) ?: return null
        if (metadata.getLong("android.media.metadata.ADVERTISEMENT") != 0L ||
            metadata.getLong("androidx.media3.common.MediaMetadata.IS_ADVERTISEMENT") != 0L
        ) return null
        val description = metadata.description
        val raw = description.mediaId
        val uri = description.mediaUri?.toString()
        val title = description.title?.toString()?.take(240) ?: return null
        val account = metadata.getString("android.media.metadata.ACCOUNT_ID")?.takeIf(String::isNotBlank)
            ?.let { digest(it.toByteArray()) }
        return when (pkg) {
            PLEX_PACKAGE -> plex?.track(viewer ?: return null, player.signer, raw ?: return null, position)
            YOUTUBE_TV_PACKAGE -> {
                val id = youtubeMediaId(raw) ?: youtubeMediaId(uri) ?: return null
                if (youtubeMediaId(uri)?.let { it != id } == true) return null
                Track(pkg, player.signer, id, title, duration, account)
            }
            else -> {
                val id = raw ?: return null
                val fingerprint = uri?.let { digest(it.toByteArray()) }
                Track(pkg, player.signer, id, title, duration, account, fingerprint)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun info(pkg: String): PlayerInfo? {
        known[pkg]?.let { return it }
        return runCatching {
            val info = packages.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val cert = info.signingInfo?.apkContentsSigners?.singleOrNull() ?: return null
            val label = packages.getApplicationLabel(info.applicationInfo ?: return null).toString()
            val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg)
            val service = packages.queryIntentServices(intent, 0).mapNotNull { it.serviceInfo }
                .singleOrNull { it.exported && it.packageName == pkg }?.let { ComponentName(pkg, it.name) }
            PlayerInfo(label, digest(cert.toByteArray()), service).also {
                if (known.size >= 64) known.clear()
                known[pkg] = it
            }
        }.getOrNull()
    }

    override fun target(track: Track): LocalPlayer? {
        if (track.packageName in PLEX_TRACKS) return plexPlayer(track)
        val info = info(track.packageName) ?: return null
        if (info.signer != track.signer) return null
        if (track.packageName != YOUTUBE_TV_PACKAGE && info.service == null) return null
        return LocalPlayer(track.packageName, info.label)
    }

    private fun plexPlayer(track: Track): LocalPlayer? {
        if (plex?.matches(viewer ?: return null, track) != true) return null
        if (builtInTarget()) return builtInPlayer
        val info = info(PLEX_PACKAGE) ?: return null
        if (track.packageName == PLEX_PACKAGE && info.signer != track.signer) return null
        return LocalPlayer(PLEX_PACKAGE, info.label)
    }

    override fun resumes(offer: Offer) = resumesHere(offer, builtInTarget())

    override fun open(offer: Offer, valid: () -> Boolean, started: (Boolean) -> Unit) {
        val track = offer.track
        known.remove(if (track.packageName in PLEX_TRACKS) PLEX_PACKAGE else track.packageName)
        if (target(track) == null) return started(false)
        val intent = when (track.packageName) {
            YOUTUBE_TV_PACKAGE -> view(watchUrl(track.id, if (offer.canResume) checkNotNull(offer.positionMs) else 0L), track.packageName)
            in PLEX_TRACKS -> plexIntent(offer) ?: return started(false)
            else -> return browse(offer, valid, started)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        started(valid() && runCatching { context.startActivity(intent) }.isSuccess)
    }

    private fun view(link: String, pkg: String) = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg)

    private fun plexIntent(offer: Offer): Intent? {
        val person = viewer ?: return null
        return when (val target = plexTarget(offer, builtInTarget())) {
            is PlexTarget.BuiltIn -> context.plexPlayerIntent(
                target.ratingKey, false, ProfileId(person), target.machine, target.positionMs,
            )
            is PlexTarget.App -> view(target.link, PLEX_PACKAGE)
        }
    }

    private fun browse(offer: Offer, valid: () -> Boolean, started: (Boolean) -> Unit) {
        val track = offer.track
        val service = info(track.packageName)?.service ?: return started(false)
        lateinit var client: MediaBrowser
        fun current() = client === browser && valid()
        val lookup = object : MediaBrowser.ItemCallback() {
            override fun onItemLoaded(item: MediaBrowser.MediaItem?) {
                if (client !== browser) return
                val played = runCatching {
                    if (!current() || item == null || !item.isPlayable || item.mediaId != track.id ||
                        item.description.title?.toString() != track.title
                    ) return@runCatching false
                    val uri = item.description.mediaUri?.toString()
                    if (track.uriHash != null && (uri == null || digest(uri.toByteArray()) != track.uriHash)) {
                        return@runCatching false
                    }
                    val player = MediaController(context, client.sessionToken)
                    if (player.packageName != track.packageName || !localSession(player) ||
                        !player.playbackState.action(PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                    ) return@runCatching false
                    val active = sessions() ?: return@runCatching false
                    if (active.any { it.state == PlayerState.PLAYING || it.state == PlayerState.BUFFERING }) return@runCatching false
                    val activity = player.sessionActivity
                    if (activity?.creatorPackage == track.packageName && activity.isActivity) {
                        if (!current()) return@runCatching false
                        activity.send()
                    } else {
                        val launch = packages.getLeanbackLaunchIntentForPackage(track.packageName)
                            ?: return@runCatching false
                        if (!current()) return@runCatching false
                        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    val controls = player.transportControls
                    if (!current()) return@runCatching false
                    expected = player.sessionToken
                    controls.playFromMediaId(track.id, null)
                    true
                }.getOrDefault(false)
                started(played)
            }

            override fun onError(itemId: String) {
                if (client === browser) started(false)
            }
        }
        val connect = object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                if (client !== browser) return
                if (!current()) return started(false)
                runCatching { client.getItem(track.id, lookup) }.onFailure { started(false) }
            }

            override fun onConnectionFailed() {
                if (client === browser) started(false)
            }

            override fun onConnectionSuspended() = onConnectionFailed()
        }
        client = MediaBrowser(context, service, connect, null)
        if (!valid()) return started(false)
        browser = client
        runCatching { client.connect() }.onFailure { started(false) }
    }

    override fun matchesDestination(token: Any) = expected == null || expected == token

    override fun cancelOpen() {
        expected = null
        val closing = browser
        browser = null
        runCatching { closing?.disconnect() }
    }

    private fun control(
        session: Playback,
        action: Long,
        valid: () -> Boolean,
        command: (MediaController.TransportControls) -> Unit,
    ): Boolean = runCatching {
        val controller = manager.getActiveSessions(component).singleOrNull { it.sessionToken == session.token } ?: return false
        if (!localSession(controller) || !session.continues(read(controller), 0) ||
            !controller.playbackState.action(action)
        ) return false
        val controls = controller.transportControls
        if (action == PlaybackState.ACTION_STOP && (!monitoring || controller.sessionToken !in watched)) return false
        if (!valid()) return false
        command(controls)
        true
    }.getOrDefault(false)

    private fun controlBuiltIn(
        session: Playback,
        valid: () -> Boolean,
        command: (BuiltInControls) -> Unit,
    ): Boolean = runCatching {
        val current = builtInSession(viewer ?: return false) ?: return false
        if (!session.continues(current, 0)) return false
        val controls = builtIn.controls ?: return false
        if (!valid()) return false
        command(controls)
        true
    }.getOrDefault(false)

    private fun ownsSession(session: Playback) = session.token == builtIn.current.value?.token

    override fun seek(session: Playback, positionMs: Long, valid: () -> Boolean) =
        if (ownsSession(session)) controlBuiltIn(session, valid) { it.seek(positionMs) }
        else control(session, PlaybackState.ACTION_SEEK_TO, valid) { it.seekTo(positionMs) }

    override fun stop(session: Playback, valid: () -> Boolean) =
        if (ownsSession(session)) controlBuiltIn(session, valid) { it.stop() }
        else control(session, PlaybackState.ACTION_STOP, valid) { it.stop() }
}
