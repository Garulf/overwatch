package com.garulf.overwatch.plex.player

import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.garulf.overwatch.plex.ItemDto
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexServerClient
import com.garulf.overwatch.plex.toPlayback
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** Call on the main thread. */
internal fun ComponentActivity.playerSession(
    dto: ItemDto,
    admin: Boolean = true,
    http: OkHttpClient = OkHttpClient(),
    playbackSync: PlaybackSync? = null,
    exit: () -> Unit = {},
): PlayerSession {
    val base = "https://plex.example.org/".toHttpUrl()
    val api = PlexServerClient(http, base.toString(), "viewer", { PlexHeaders("id", "1", "14", "TV") })
    val media = checkNotNull(dto.toPlayback(api, base, http, "session"))
    val timer = SleepTimer(lifecycleScope, MutableStateFlow(OWNER_PROFILE), PowerController({ admin }, {}))
    return PlayerSession(
        this, media, playbackSync ?: PlaybackSync(lifecycleScope), lifecycleScope, lifecycleScope,
        BuiltInPlayer(), OWNER_PROFILE, sleepTimer = timer, exit = exit,
    )
}

internal fun answeringHttp(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
        .code(200).message("OK").body("".toResponseBody()).build()
}.build()

/** Reports a loaded video to the session, as its player would. */
@OptIn(UnstableApi::class)
internal fun PlayerSession.reportReady(playing: Boolean, positionMs: Long) {
    seek(positionMs)
    player.playWhenReady = playing
    onEvents(
        object : ForwardingPlayer(player) {
            override fun getPlaybackState() = Player.STATE_READY
        },
        Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build()),
    )
}
