package com.garulf.overwatch.profile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.data.AppPrefDao
import com.garulf.overwatch.data.LaunchDao
import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlexDao
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileEraserTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val kid = ProfileId("p00000001")
    private val calls = mutableListOf<String>()

    @After
    fun tearDown() = scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()

    private inline fun <reified T : Any> recorder(name: String): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            calls += "$name.${method.name}(${args.orEmpty().filterIsInstance<String>().joinToString()})"
            Unit
        } as T

    private fun dataStore(name: String) =
        PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "$name.preferences_pb") })

    private val settings by lazy { SettingsStore(dataStore("settings"), TemperatureUnit.CELSIUS) }
    private val secrets by lazy { SecretStore(dataStore("secrets")) }
    private val sessionStore by lazy { dataStore("session") }
    private val session by lazy { ProfileSession(sessionStore, settings.profiles, scope) }

    private fun eraser() = RoomProfileEraser(
        transaction = { block -> calls += "transaction.begin"; block(); calls += "transaction.end" },
        appPrefs = recorder<AppPrefDao>("appPrefs"),
        launches = recorder<LaunchDao>("launches"),
        playDefaults = recorder<PlayDefaultDao>("playDefaults"),
        plex = recorder<PlexDao>("plex"),
        steam = recorder<SteamDao>("steam"),
        settings = settings,
        secrets = secrets,
        session = session,
        forgetActivity = { calls += "activity.forget(${it.value})" },
        forgetWatchLater = { calls += "watchLater.forget(${it.value})" },
        forgetArtwork = { calls += "artwork.forget(${it.value})" },
        forgetGameLists = { calls += "gameLists.forget(${it.value})" },
        forgetHomeRows = { calls += "homeRows.forget(${it.value})" },
        forgetRecent = { calls += "recent.forget(${it.value})" },
        forgetRemoteButtons = { calls += "remoteButtons.forget(${it.value})" },
        forgetYouTubeActivity = { calls += "youtube.forget(${it.value})" },
        pruneYouTube = { calls += "youtube.prune(${settings.settings.first().youtubeChannels.keys})" },
        revokeYouTube = { token -> calls += "youtube.revoke($token, stored=${runBlocking { secrets.youtubeAccounts.first().keys }})" },
    )

    @Test
    fun eraseClearsEveryStore() = runBlocking {
        settings.setSteamId(kid, "76561198000000001")
        settings.updateYouTubeChannels(kid) { listOf("UC0000000000000000000001") }
        settings.updateProfiles { it + Profile(kid, "Test Kid", AvatarArt.SUN, AccentColor.GREEN, pinHash = null, plexUser = null) }
        settings.setYouTubeAccountChannels(kid, listOf("UC0000000000000000000002"))
        secrets.updateYouTubeAccounts { mapOf(kid.value to YouTubeAccount("kid-refresh", "Kid", 1L), "owner" to YouTubeAccount("owner-refresh")) }
        secrets.updatePlexProfileTokens { mapOf(kid.value to PlexProfileTokens("test-uuid-2", "test-user-token")) }
        session.setFailures(kid, PinFailures(5, 1_000))

        eraser().erase(kid)

        assertEquals(
            listOf(
                "transaction.begin",
                "appPrefs.deleteProfile(p00000001)",
                "launches.deleteProfile(p00000001)",
                "playDefaults.deleteProfile(p00000001)",
                "plex.deleteProfile(p00000001)",
                "steam.clearProfile(p00000001)",
                "transaction.end",
                "activity.forget(p00000001)",
                "watchLater.forget(p00000001)",
                "artwork.forget(p00000001)",
                "gameLists.forget(p00000001)",
                "homeRows.forget(p00000001)",
                "recent.forget(p00000001)",
                "remoteButtons.forget(p00000001)",
                "youtube.forget(p00000001)",
                "youtube.prune([])",
                "youtube.revoke(kid-refresh, stored=[owner])",
            ),
            calls,
        )
        assertTrue(settings.settings.first().steamIds.isEmpty())
        assertTrue(settings.settings.first().youtubeChannels.isEmpty())
        assertTrue(settings.settings.first().youtubeAccountChannels.isEmpty())
        assertEquals(setOf("owner"), secrets.youtubeAccounts.first().keys)
        assertTrue(secrets.plexProfileTokens.first().isEmpty())
        assertNull(session.failures(kid))
    }

    @Test
    fun erasingTheActiveProfileLeavesTheOwnerActive() = runBlocking {
        session.setActive(kid)

        eraser().erase(kid)

        assertEquals(OWNER_PROFILE.value, sessionStore.data.first()[SessionKeys.ACTIVE_PROFILE_ID])
    }

    @Test
    fun ownerNeverErased() {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { eraser().erase(OWNER_PROFILE) } }
        assertTrue(calls.isEmpty())
    }

    @Test
    fun erasingAProfileWithoutAGoogleSignInRevokesNothing() = runBlocking {
        eraser().erase(kid)
        assertTrue(calls.none { it.startsWith("youtube.revoke") })
    }
}
