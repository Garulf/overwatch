package com.garulf.overwatch.games.play

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.targetApp
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import com.garulf.overwatch.stream.StreamClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

sealed interface GameLaunch {
    data object Started : GameLaunch
    data object MoonlightMissing : GameLaunch
    data object SteamLinkMissing : GameLaunch
    data object NoTarget : GameLaunch
    data object NoWakeAddress : GameLaunch
    data object WakeFailed : GameLaunch
    data object StreamFailed : GameLaunch
}

class GameLauncher(
    private val host: GameHost,
    private val starter: GameIntentStarter,
    private val recorder: LaunchRecorder,
    private val findGame: suspend (key: String, profile: ProfileId) -> GameEntry?,
    val streamClient: Flow<StreamClient> = flowOf(StreamClient.MOONLIGHT_APP),
    private val clock: () -> Instant,
) {
    @Volatile
    private var started = false

    /** True once after a successful launch: the next Home resume should force a refresh. */
    fun consumeStarted(): Boolean = started.also { started = false }

    /** [client] overrides the Stream games with setting for this one launch. [onWaking] runs if the PC has to be woken first. */
    suspend fun launch(
        entry: GameEntry,
        option: GameOption,
        profile: ProfileId,
        client: StreamClient? = null,
        onWaking: () -> Unit = {},
    ): GameLaunch =
        when (option) {
            GameOption.MOONLIGHT -> launchMoonlight(entry, profile, client ?: streamClient.first(), onWaking)
            GameOption.STEAM_LINK -> started(entry, profile, start(LaunchIntent.SteamLink), GameLaunch.SteamLinkMissing)
        }

    suspend fun wakeOnly(): Boolean = host.wakeOnly()

    fun openMoonlight(): Boolean = start(LaunchIntent.MoonlightHome)

    private suspend fun launchMoonlight(entry: GameEntry, profile: ProfileId, client: StreamClient, onWaking: () -> Unit): GameLaunch {
        if (entry.targetApp == null) return GameLaunch.NoTarget
        if (host.state.value == HostState.Checking) host.check()
        if (host.state.value.isUnpaired()) return GameLaunch.NoTarget
        var current = entry
        if (host.state.value !is HostState.Awake) {
            wake(onWaking)?.let { return it }
            current = findGame(entry.key, profile) ?: return GameLaunch.NoTarget
        }
        val app = current.targetApp ?: return GameLaunch.NoTarget
        val awake = host.state.value as? HostState.Awake
        if (awake == null || !awake.paired) return GameLaunch.NoTarget
        if (client == StreamClient.OVERWATCH) {
            return started(current, profile, start(LaunchIntent.OverwatchStream(app.appId, app.title, current.key, profile)), GameLaunch.StreamFailed)
        }
        val intent = LaunchIntent.MoonlightApp(awake.info.uniqueId, awake.info.hostname, app.appId, app.title)
        return started(current, profile, start(intent), GameLaunch.MoonlightMissing)
    }

    private suspend fun wake(onWaking: () -> Unit): GameLaunch? {
        if (!host.canWake.value) return GameLaunch.NoWakeAddress
        onWaking()
        return if (host.wakeAndWait()) null else GameLaunch.WakeFailed
    }

    private fun HostState.isUnpaired() = this is HostState.Awake && !paired

    private suspend fun started(entry: GameEntry, profile: ProfileId, ok: Boolean, missing: GameLaunch): GameLaunch {
        if (!ok) return missing
        try {
            recorder.record(profile.value, entry.key, clock().toEpochMilli())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        started = true
        return GameLaunch.Started
    }

    private fun start(intent: LaunchIntent): Boolean =
        try {
            starter.start(intent)
        } catch (_: Exception) {
            false
        }
}
