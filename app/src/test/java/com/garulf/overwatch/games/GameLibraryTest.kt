package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamAssets
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeSteam(initial: List<SteamGame>?) : SteamLibrary {
    val owned = MutableStateFlow(initial)
    override fun status(profile: ProfileId): Flow<SteamStatus> = error("unused")
    override fun games(profile: ProfileId): Flow<List<SteamGame>?> = owned
    override fun assets(appId: Int): Flow<SteamAssets?> = error("unused")
    override suspend fun assetsNow(appId: Int): SteamAssets? = error("unused")
    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): SteamStatus = SteamStatus.Ready
}

private class FakeHost(initialApps: List<HostApp>?, initialState: HostState = HostState.Asleep) : GameHost {
    val appList = MutableStateFlow(initialApps)
    val hostState = MutableStateFlow(initialState)
    override val config: StateFlow<GameHostConfig?> = MutableStateFlow(null)
    override val state: StateFlow<HostState> get() = hostState
    override val apps: Flow<List<HostApp>?> get() = appList
    override val canWake: StateFlow<Boolean> = MutableStateFlow(false)
    override suspend fun check(): HostState = hostState.value
    override suspend fun refreshApps(maxAgeMs: Long) = Unit
    override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long) = false
    override suspend fun wakeOnly() = false
    override fun startPolling(owner: Any) = Unit
    override fun stopPolling(owner: Any) = Unit
    override suspend fun forgetApps() = Unit
    override suspend fun appArt(hostId: String, appId: String): ByteArray? = null
}

private fun awake(paired: Boolean) = HostState.Awake(
    ServerInfo("testhost", "u", "7.1", 47984, null, paired, null),
    paired,
)

private val portal = SteamGame(620, "Portal 2", 0, 0, null)
private val bigPicture = HostApp("1", "Steam Big Picture", false)

@OptIn(ExperimentalCoroutinesApi::class)
class GameLibraryTest {
    @Test
    fun nullUntilEitherSourceKnown() = runTest {
        val steam = FakeSteam(null)
        val library = GameLibrary(steam, FakeHost(null))
        assertNull(library.games(OWNER_PROFILE).first())
        steam.owned.value = listOf(portal)
        assertEquals(listOf("steam:620"), library.games(OWNER_PROFILE).first()?.map { it.key })
    }

    @Test
    fun hostKnownAloneIsEnough() = runTest {
        val library = GameLibrary(FakeSteam(null), FakeHost(listOf(bigPicture)))
        assertEquals(listOf("hostapp:steam-big-picture"), library.games(OWNER_PROFILE).first()?.map { it.key })
    }

    @Test
    fun steamOnlyWhenHostNeverPaired() = runTest {
        val library = GameLibrary(FakeSteam(listOf(portal)), FakeHost(null))
        val games = library.games(OWNER_PROFILE).first()!!
        assertEquals(1, games.size)
        assertTrue(games.all { it.target == StreamTarget.None })
    }

    @Test
    fun recomputesWhenHostAppsChange() = runTest {
        val host = FakeHost(null)
        val library = GameLibrary(FakeSteam(listOf(portal)), host)
        assertEquals(StreamTarget.None, library.game("steam:620", OWNER_PROFILE).first()?.target)
        host.appList.value = listOf(bigPicture)
        assertEquals(StreamTarget.BigPicture(bigPicture), library.game("steam:620", OWNER_PROFILE).first()?.target)
        assertNull(library.game("steam:999", OWNER_PROFILE).first())
    }

    @Test
    fun unpairedAwakeHostIgnoresCachedApps() = runTest {
        val host = FakeHost(listOf(bigPicture), awake(paired = false))
        val games = GameLibrary(FakeSteam(listOf(portal)), host).games(OWNER_PROFILE).first()!!
        assertEquals(listOf("steam:620"), games.map { it.key })
        assertTrue(games.all { it.target == StreamTarget.None })
        host.hostState.value = awake(paired = true)
        assertEquals(2, GameLibrary(FakeSteam(listOf(portal)), host).games(OWNER_PROFILE).first()!!.size)
    }
}
