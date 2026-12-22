package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.play.GameDefaultStore
import com.garulf.overwatch.games.play.GameIntentStarter
import com.garulf.overwatch.games.play.GameOption
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamAssets
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.SteamStoreInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

internal val tf2 = SteamGame(440, "Team Fortress 2", playtimeForeverMin = 2550, playtime2WeeksMin = 216, lastPlayedAt = 1_000L)
internal val portalGame = SteamGame(620, "Portal 2", playtimeForeverMin = 60, playtime2WeeksMin = 0, lastPlayedAt = 500L)
internal val tf2App = HostApp("7", "Team Fortress 2", false)
internal val info = ServerInfo("testhost", "11111111-2222-3333-4444-555555555555", "7.1", 47984, null, true, null)
internal val awake = HostState.Awake(info, paired = true)
internal val tf2Running = HostState.Awake(info.copy(currentGame = tf2App.appId), paired = true)

internal class FakeSteam(initial: List<SteamGame>?, initialStatus: SteamStatus = SteamStatus.Ready) : SteamLibrary {
    val owned = MutableStateFlow(initial)
    val status = MutableStateFlow(initialStatus)
    override fun status(profile: ProfileId): Flow<SteamStatus> = status
    override fun games(profile: ProfileId): Flow<List<SteamGame>?> = owned
    override fun assets(appId: Int): Flow<SteamAssets?> = error("unused")
    override suspend fun assetsNow(appId: Int): SteamAssets? = error("unused")
    val refreshes = mutableListOf<Long>()
    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): SteamStatus {
        refreshes += maxAgeMs
        return status.value
    }

    val infos = MutableStateFlow<Map<Int, SteamStoreInfo>>(emptyMap())
    val names = MutableStateFlow<Map<Int, String>>(emptyMap())
    val storeRefreshes = mutableListOf<Int>()
    override fun storeInfo(appId: Int): Flow<SteamStoreInfo?> = infos.map { it[appId] }
    var storeInfosGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun storeInfos(appIds: List<Int>): Map<Int, SteamStoreInfo> {
        storeInfosGate?.await()
        return infos.value.filterKeys { it in appIds }
    }
    override fun tagNames(): Flow<Map<Int, String>> = names
    override suspend fun refreshStoreInfo(appId: Int) {
        storeRefreshes += appId
    }
}

internal class FakeHost(
    initial: HostState,
    canWakeNow: Boolean = true,
    hostConfig: GameHostConfig? = GameHostConfig("192.168.1.20", name = "testhost"),
    initialApps: List<HostApp>? = listOf(tf2App),
) : GameHost {
    val hostState = MutableStateFlow(initial)
    val appList = MutableStateFlow(initialApps)
    var wakeGate: CompletableDeferred<Unit>? = null
    var wakeFailure: Exception? = null
    var wakeCalls = 0
    var wakeOnlyCalls = 0
    var wakeOnlyResult = true
    var appRefreshes = 0
    val pollers = mutableListOf<String>()
    override val config: StateFlow<GameHostConfig?> = MutableStateFlow(hostConfig)
    override val state: StateFlow<HostState> get() = hostState
    override val apps: Flow<List<HostApp>?> get() = appList
    override val canWake: StateFlow<Boolean> = MutableStateFlow(canWakeNow)
    var checksTo: HostState? = null
    override suspend fun check(): HostState {
        checksTo?.let { hostState.value = it }
        return hostState.value
    }
    override suspend fun refreshApps(maxAgeMs: Long) { appRefreshes++ }
    override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long): Boolean {
        wakeCalls++
        wakeFailure?.let { throw it }
        hostState.value = HostState.Waking
        wakeGate?.await()
        hostState.value = awake
        return true
    }
    override suspend fun wakeOnly(): Boolean {
        wakeOnlyCalls++
        if (wakeOnlyResult) hostState.value = HostState.Waking
        return wakeOnlyResult
    }
    override fun startPolling(owner: Any) { pollers += "start" }
    override fun stopPolling(owner: Any) { pollers += "stop" }
    override suspend fun forgetApps() = Unit
    override suspend fun appArt(hostId: String, appId: String): ByteArray? = null

    var stopGate: CompletableDeferred<Unit>? = null
    var stopFailure: Exception? = null
    var stopResult = true
    var stopCalls = 0
    override suspend fun stopGame(): Boolean {
        stopCalls++
        stopGate?.await()
        stopFailure?.let { throw it }
        if (stopResult) hostState.value = awake
        return stopResult
    }
}

internal class FakeDefaults : GameDefaultStore {
    val stored = MutableStateFlow<Map<String, GameOption>>(emptyMap())
    override fun observe(profileId: String, key: String): Flow<GameOption?> = stored.map { it[key] }
    override suspend fun set(profileId: String, key: String, option: GameOption) {
        stored.value = stored.value + (key to option)
    }
}

internal class RecordingStarter : GameIntentStarter {
    val started = mutableListOf<LaunchIntent>()
    var accepts = true
    override fun start(intent: LaunchIntent): Boolean {
        started += intent
        return accepts
    }
}
