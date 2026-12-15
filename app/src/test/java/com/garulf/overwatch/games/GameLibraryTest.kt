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
    override suspend fun stopGame() = false
}

private fun awake(paired: Boolean) = HostState.Awake(
    ServerInfo("testhost", "u", "7.1", 47984, null, paired, null),
    paired,
)

private val portal = SteamGame(620, "Portal 2", 0, 0, null)
private val bigPicture = HostApp("1", "Steam Big Picture", false)

private class FakeArtMatches : ArtMatches {
    val known = MutableStateFlow<Map<String, Int>>(emptyMap())
    val resolved = mutableListOf<Collection<String>>()
    override val matches: Flow<Map<String, Int>> = known
    override suspend fun resolve(titles: Collection<String>) { resolved += titles }
    override suspend fun setOverride(title: String, pin: ArtPin) {
        val key = normalizeTitle(title)
        known.value = when (pin) {
            is ArtPin.App -> known.value + (key to pin.appId)
            else -> known.value - key
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GameLibraryTest {
    @Test
    fun hiddenGamesStayAddressableButAreMissingFromNormalListings() = runTest {
        val owner = MutableStateFlow(GameLists(hidden = setOf("steam:620", "hostapp:hades")))
        val library = GameLibrary(
            FakeSteam(listOf(portal)),
            FakeHost(listOf(HostApp("3", "Hades", false))),
            lists = { if (it == OWNER_PROFILE) owner else MutableStateFlow(GameLists()) },
        )
        assertTrue(library.games(OWNER_PROFILE).first()!!.isEmpty())
        assertEquals(2, library.games(ProfileId("kid")).first()!!.size)
        assertEquals(portal, library.game("steam:620", OWNER_PROFILE).first()?.steam)
        assertEquals("Hades", library.game("hostapp:hades", OWNER_PROFILE).first()?.title)
        owner.value = GameLists()
        assertEquals(2, library.games(OWNER_PROFILE).first()!!.size)
    }

    @Test
    fun gridLookupFollowsTheTvSettingWithoutRequiringASteamAccount() = runTest {
        val game = HostApp("3", "Super Smash Bros. Ultimate", false)
        val enabled = MutableStateFlow(false)
        val library = GameLibrary(FakeSteam(null), FakeHost(listOf(game)), gridEnabled = enabled)
        suspend fun header() = library.games(OWNER_PROFILE).first()!!.single().gridArt(GridKind.HEADER)
        assertNull(header())
        enabled.value = true
        assertEquals(SteamGridArt(game.title, GridKind.HEADER), header())
        enabled.value = false
        assertNull(header())
    }

    @Test
    fun onlyHostAppsWithoutAnOwnedGameAreLookedUp() = runTest {
        val art = FakeArtMatches()
        val host = FakeHost(listOf(HostApp("2", "Portal 2", false), HostApp("3", "Hades", false), HostApp("4", "Desktop", false), bigPicture))
        GameLibrary(FakeSteam(listOf(portal)), host, artMatches = art).matchHostArt(OWNER_PROFILE)
        assertEquals(listOf(listOf("Hades")), art.resolved)
    }

    @Test
    fun nothingIsLookedUpBeforeAnythingIsAsked() = runTest {
        val art = FakeArtMatches()
        GameLibrary(FakeSteam(null), FakeHost(listOf(HostApp("3", "Hades", false))), artMatches = art).games(OWNER_PROFILE).first()
        assertTrue(art.resolved.isEmpty())
    }

    @Test
    fun aPinnedAppIdReachesTheEntry() = runTest {
        val art = FakeArtMatches()
        val library = GameLibrary(FakeSteam(null), FakeHost(listOf(HostApp("3", "Hades", false))), artMatches = art)
        assertNull(library.game("hostapp:hades", OWNER_PROFILE).first()?.artAppId)
        library.pinSteamApp("Hades", ArtPin.App(1145360))
        assertEquals(1145360, library.game("hostapp:hades", OWNER_PROFILE).first()?.artAppId)
        library.pinSteamApp("Hades", ArtPin.Automatic)
        assertNull(library.game("hostapp:hades", OWNER_PROFILE).first()?.artAppId)
    }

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
