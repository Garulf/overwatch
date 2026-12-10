package com.garulf.overwatch.games.play

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.targetApp
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

sealed interface GameLaunch {
    data object Started : GameLaunch
    data object MoonlightMissing : GameLaunch
    data object SteamLinkMissing : GameLaunch
    data object NoTarget : GameLaunch
    data object NoWakeAddress : GameLaunch
    data object WakeFailed : GameLaunch
}

class GameLauncher(
    private val host: GameHost,
    private val starter: GameIntentStarter,
    private val recorder: LaunchRecorder,
    private val findGame: suspend (key: String, profile: ProfileId) -> GameEntry?,
    private val clock: () -> Instant,
) {
    @Volatile
    private var started = false

    /** True once after a successful launch: the next Home resume should force a refresh. */
    fun consumeStarted(): Boolean = started.also { started = false }

    suspend fun launch(entry: GameEntry, option: GameOption, profile: ProfileId): GameLaunch =
        when (option) {
            GameOption.MOONLIGHT -> launchMoonlight(entry, profile)
            GameOption.STEAM_LINK -> started(entry, profile, start(LaunchIntent.SteamLink), GameLaunch.SteamLinkMissing)
        }

    suspend fun wakeOnly(): Boolean = host.wakeOnly()

    fun openMoonlight(): Boolean = start(LaunchIntent.MoonlightHome)

    private suspend fun launchMoonlight(entry: GameEntry, profile: ProfileId): GameLaunch {
        if (entry.targetApp == null) return GameLaunch.NoTarget
        if (host.state.value == HostState.Checking) host.check()
        if (host.state.value.isUnpaired()) return GameLaunch.NoTarget
        var current = entry
        if (host.state.value !is HostState.Awake) {
            wake()?.let { return it }
            current = findGame(entry.key, profile) ?: return GameLaunch.NoTarget
        }
        val app = current.targetApp ?: return GameLaunch.NoTarget
        val awake = host.state.value as? HostState.Awake
        if (awake == null || !awake.paired) return GameLaunch.NoTarget
        val intent = LaunchIntent.MoonlightApp(awake.info.uniqueId, awake.info.hostname, app.appId, app.title)
        return started(current, profile, start(intent), GameLaunch.MoonlightMissing)
    }

    private suspend fun wake(): GameLaunch? = when {
        !host.canWake.value -> GameLaunch.NoWakeAddress
        !host.wakeAndWait() -> GameLaunch.WakeFailed
        else -> null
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
