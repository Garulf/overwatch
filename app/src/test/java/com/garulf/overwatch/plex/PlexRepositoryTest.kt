package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.PlexSecrets
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlexRepositoryTest {
    private val machineId = "0123456789abcdef0123456789abcdef01234567"
    private val lan = "http://192.168.1.10:32400"
    private val newLan = "http://192.168.1.20:32400"
    private val now = 10_000_000L
    private val profile = OWNER_PROFILE
    private val secrets = PlexSecrets("test-account-token", "test-server-token")

    private fun config(machine: String = machineId) =
        PlexServerConfig(machine, "Test Server", listOf(lan, "https://192-168-1-10.abc.plex.direct:32400"), lan)

    private class Env {
        val reachable = mutableSetOf<String>()
        var failure: IOException? = null
        var continueItems = listOf(plexItem("1"))
        var sections = listOf<PlexSection>()
        var sectionItems = mapOf<String, List<PlexItem>>()
        var childrenByKey = mapOf<String, List<PlexItem>>()
        var details = mapOf<String, PlexDetail?>()
        var continueCalls = 0
        var sectionCalls = 0
        var setWatchedCalls = 0
        var resourcesCalls = 0
        val resourcesTokens = mutableListOf<String>()
        var onRequest: () -> Unit = {}
        var resources = listOf<PlexResource>()
        var resourcesFailure: IOException? = null
        var resourcesGate: CompletableDeferred<Unit>? = null
        val probed = mutableListOf<String>()
        val saved = mutableListOf<PlexServerConfig>()
        val requestedUris = mutableListOf<String>()
        val tokensUsed = mutableListOf<String>()
        val rejectedTokens = mutableSetOf<String>()
        val savedProfileTokens = mutableListOf<Pair<ProfileId, String>>()
        var sessions = listOf<PlexSession>()
        var recentBySection = mapOf<String, List<PlexItem>>()
        var playedBySection = mapOf<String, List<PlexItem>>()
        var unwatchedBySection = mapOf<String, List<PlexItem>>()
        var recentCalls = 0
        var unwatchedCalls = 0
        var related = mapOf<String, List<PlexHub>>()
        var hubItems = mapOf<String, List<PlexItem>>()
        var filtered = mapOf<String, List<PlexItem>>()
        var relatedCalls = 0
        var relatedDelayMs = 0L
        var enrichmentFailure: IOException? = null

        fun server(uri: String, token: String = "") = object : PlexServerApi {
            private fun guard() {
                onRequest()
                requestedUris += uri
                tokensUsed += token
                if (token in rejectedTokens) throw PlexUnauthorizedException()
                if (uri !in reachable) throw IOException("unreachable")
                failure?.let { throw it }
            }

            override suspend fun sections(): List<PlexSection> { guard(); sectionCalls++; return sections }
            override suspend fun sectionItems(section: PlexSection): List<PlexItem> { guard(); return sectionItems.getValue(section.key) }
            override suspend fun recentlyAdded(section: PlexSection): List<PlexItem> { guard(); recentCalls++; return recentBySection[section.key].orEmpty() }
            override suspend fun recentlyPlayed(section: PlexSection): List<PlexItem> {
                guard()
                return playedBySection.getValue(section.key)
            }
            override suspend fun unwatchedMovies(section: PlexSection): List<PlexItem> { guard(); unwatchedCalls++; return unwatchedBySection[section.key].orEmpty() }
            override suspend fun children(ratingKey: String): List<PlexItem> { guard(); return childrenByKey[ratingKey].orEmpty() }
            override suspend fun detail(ratingKey: String, includeOnDeck: Boolean): PlexDetail? { guard(); return details[ratingKey] }
            override suspend fun playback(ratingKey: String): PlexPlayback? {
                guard()
                val http = OkHttpClient()
                val client = PlexServerClient(http, uri, token, { PlexHeaders("id", "1", "14", "TV") })
                val media = MediaDto(parts = listOf(PartDto(1, "/library/parts/1/file.mkv")))
                return ItemDto(ratingKey, "movie", media = listOf(media)).toPlayback(client, uri.toHttpUrl(), http, "session")
            }
            override suspend fun continueWatching(): List<PlexItem> { guard(); continueCalls++; return continueItems }
            override suspend fun sessions(): List<PlexSession> { guard(); return sessions }
            override suspend fun setWatched(ratingKey: String, watched: Boolean) { guard(); setWatchedCalls++ }
            override suspend fun selectStreams(partId: Long, audioStreamId: Long?, subtitleStreamId: Long?) { guard() }
            override suspend fun relatedHubs(ratingKey: String, count: Int): List<PlexHub> {
                guard()
                relatedCalls++
                enrichmentFailure?.let { throw it }
                if (relatedDelayMs > 0) kotlinx.coroutines.delay(relatedDelayMs)
                return related[ratingKey].orEmpty()
            }
            override suspend fun hubItems(key: String): List<PlexItem> { guard(); return hubItems[key].orEmpty() }
            override suspend fun sectionFiltered(sectionKey: String, filter: String, kind: PlexKind): List<PlexItem> {
                guard()
                enrichmentFailure?.let { throw it }
                return filtered["$sectionKey?$filter"].orEmpty()
            }
        }

        val tv = object : PlexTvApi {
            override suspend fun createPin() = error("unused")
            override suspend fun pollPin(id: Long) = error("unused")
            override suspend fun homeUsers(accountToken: String): List<PlexHomeUser> = error("unused")
            override suspend fun switchUser(accountToken: String, uuid: String, pin: String?): String = error("unused")
            override suspend fun resources(accountToken: String): List<PlexResource> {
                resourcesCalls++
                resourcesTokens += accountToken
                resourcesGate?.await()
                resourcesFailure?.let { throw it }
                return resources
            }
        }
    }

    private class Harness(
        val env: Env,
        val cache: InMemoryPlexCache,
        val account: MutableStateFlow<PlexAccount?>,
        val repository: PlexRepository,
    )

    private fun TestScope.repositoryOver(
        account: kotlinx.coroutines.flow.Flow<PlexAccount?>,
        env: Env,
        cache: InMemoryPlexCache,
        serverFor: (String, String) -> PlexServerApi = { uri, token -> env.server(uri, token) },
        saveServer: suspend (PlexServerConfig) -> Unit = { env.saved += it },
    ) = PlexRepository(
        saveProfileServerToken = { id, _, token -> env.savedProfileTokens += id to token },
        account = account,
        serverFor = serverFor,
        tv = env.tv,
        prober = ConnectionProber({ uri -> env.probed += uri; if (uri in env.reachable) machineId else null }),
        cache = cache,
        saveServer = saveServer,
        clock = { now },
        scope = backgroundScope,
        io = StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.harness(
        account: PlexAccount?,
        cache: InMemoryPlexCache = InMemoryPlexCache(),
        env: Env = Env().apply { reachable += lan },
        persistedMachineId: String? = null,
        onMachineIdSaved: (String) -> Unit = {},
        clock: () -> Long = { now },
        onServerChanged: suspend () -> Unit = {},
    ): Harness {
        val accountFlow = MutableStateFlow(account)
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        val repository = PlexRepository(
            saveProfileServerToken = { id, _, token -> env.savedProfileTokens += id to token },
            account = accountFlow,
            serverFor = { uri, token -> env.server(uri, token) },
            tv = env.tv,
            prober = ConnectionProber({ uri -> env.probed += uri; if (uri in env.reachable) machineId else null }),
            cache = cache,
            saveServer = { env.saved += it },
            clock = clock,
            scope = backgroundScope,
            io = dispatcher,
            loadMachineId = { persistedMachineId },
            saveMachineId = onMachineIdSaved,
            onServerChanged = onServerChanged,
        )
        runCurrent()
        return Harness(env, cache, accountFlow, repository)
    }

    private fun signedIn() = PlexAccount(config(), secrets)

    private suspend fun Flow<List<PlexItem>?>.current() = first()

    @Test
    fun artTargetFollowsAccount() = runTest {
        val h = harness(signedIn())
        val target = checkNotNull(h.repository.artTarget())
        assertEquals(secrets.serverToken, target.second)
        assertEquals(h.repository.serverUri.value, target.first.toString().trimEnd('/'))
        h.account.value = null
        runCurrent()
        assertNull(h.repository.artTarget())
    }

    @Test
    fun constructionAndObservingDoNotFetch() = runTest {
        val h = harness(signedIn())
        listOf(
            h.repository.continueWatching(profile),
            h.repository.library(PlexKind.MOVIE, profile),
            h.repository.children("5", profile),
        ).forEach { backgroundScope.launch { it.collect {} } }
        backgroundScope.launch { h.repository.item("1", profile).collect {} }
        runCurrent()
        assertEquals(0, h.env.requestedUris.size)
        assertEquals(0, h.env.probed.size)
        assertEquals(0, h.env.resourcesCalls)
    }

    @Test
    fun statusIsLoadingUntilFirstAccountEmission() = runTest {
        val account = kotlinx.coroutines.flow.MutableSharedFlow<PlexAccount?>()
        val repository = repositoryOver(account, Env(), InMemoryPlexCache())
        runCurrent()
        assertEquals(PlexStatus.Loading, repository.status.value)
        account.emit(signedIn())
        runCurrent()
        assertEquals(PlexStatus.Ready, repository.status.value)
    }

    @Test
    fun signedOutContinueIsEmpty() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("1")), now) }
        val h = harness(null, cache)
        assertEquals(listOf("1"), cache.observeList("owner", ListKeys.CONTINUE).first()?.map { it.ratingKey })
        assertEquals(emptyList<PlexItem>(), h.repository.continueWatching(profile).first())
        assertEquals(PlexStatus.SignedOut, h.repository.status.value)
        h.repository.refreshContinue(profile)
        assertEquals(0, h.env.continueCalls)
    }

    private val movieSection = PlexSection("1", PlexKind.MOVIE, "Movies")
    private val showSection = PlexSection("2", PlexKind.SHOW, "TV Shows")

    private fun Env.withRecentContent() = apply {
        reachable += lan
        sections = listOf(movieSection, showSection)
        recentBySection = mapOf("1" to listOf(plexItem("m1")), "2" to listOf(plexItem("e1", PlexKind.EPISODE)))
        unwatchedBySection = mapOf("1" to listOf(plexItem("u1"), plexItem("u2")))
    }

    @Test
    fun recentlyPlayedMergesOnlyTheRequestedKindAndUsesTheViewersToken() = runTest {
        val env = Env().withRecentContent().apply {
            sections += movieSection.copy(key = "3")
            playedBySection = mapOf(
                "1" to listOf(plexItem("1").copy(lastViewedAt = 1500), plexItem("2").copy(lastViewedAt = 500)),
                "3" to listOf(plexItem("3").copy(lastViewedAt = 2000), plexItem("2").copy(lastViewedAt = 1000)),
            )
        }
        val h = harness(kidAccount(), env = env)
        val movies = h.repository.recentlyPlayed(PlexKind.MOVIE, kid)
        assertNull(movies.first())
        assertTrue(env.tokensUsed.isEmpty())
        h.repository.refreshRecentlyPlayed(PlexKind.MOVIE, kid)
        assertEquals(listOf("3", "1", "2"), movies.first()?.map { it.ratingKey })
        assertEquals(listOf(2000L, 1500L, 1000L), movies.first()?.map { it.lastViewedAt })
        assertEquals(List(3) { kidTokens.serverToken }, env.tokensUsed)
        assertNull(h.repository.recentlyPlayed(PlexKind.SHOW, kid).first())
        assertNull(h.repository.recentlyPlayed(PlexKind.MOVIE, profile).first())
        env.failure = IOException("offline")
        h.repository.refreshRecentlyPlayed(PlexKind.MOVIE, kid)
        assertEquals(listOf("3", "1", "2"), movies.first()?.map { it.ratingKey })
    }

    @Test
    fun recentlyPlayedKeepsTheNewestHundredEpisodesAndReplacesAnEmptyHistory() = runTest {
        val env = Env().withRecentContent().apply {
            sections += showSection.copy(key = "3")
            playedBySection = mapOf(
                "2" to (1L..100L).map { plexItem(it.toString(), PlexKind.EPISODE).copy(lastViewedAt = it) },
                "3" to listOf(episode.copy(ratingKey = "101", lastViewedAt = 101)),
            )
        }
        val h = harness(managedViewer(), env = env)
        val episodes = h.repository.recentlyPlayed(PlexKind.SHOW, profile)
        h.repository.refreshRecentlyPlayed(PlexKind.SHOW, profile)
        assertEquals((101 downTo 2).map { it.toString() }, episodes.first()?.map { it.ratingKey })
        assertNull(h.cache.observeList(profile.value, ListKeys.recentlyPlayed(PlexKind.SHOW)).first())
        env.playedBySection = mapOf("2" to emptyList(), "3" to emptyList())
        h.repository.refreshRecentlyPlayed(PlexKind.SHOW, profile)
        assertEquals(emptyList<PlexItem>(), episodes.first())
    }

    @Test
    fun relinkingDuringHistoryFetchDiscardsTheOldViewersResults() = runTest {
        val env = Env().withRecentContent().apply {
            playedBySection = mapOf("1" to listOf(plexItem("old").copy(lastViewedAt = 1000)))
        }
        val h = harness(kidAccount(), env = env)
        env.onRequest = { h.account.value = relinkedKid() }
        h.repository.refreshRecentlyPlayed(PlexKind.MOVIE, kid)
        runCurrent()
        assertNull(h.repository.recentlyPlayed(PlexKind.MOVIE, kid).first())
        assertNull(h.cache.observeItem(kid.value, "old").first())
    }

    @Test
    fun refreshRecentCachesBothLists() = runTest {
        val h = harness(signedIn(), env = Env().withRecentContent())
        h.repository.refreshRecent(profile)
        assertEquals(listOf("m1", "e1"), h.repository.recent(profile).first().map { it.ratingKey })
        assertEquals(listOf("u1", "u2"), h.repository.unwatched(profile).first().map { it.ratingKey })
        assertEquals(listOf("m1", "e1"), h.cache.observeList("owner", ListKeys.RECENT).first()?.map { it.ratingKey })
        assertEquals(listOf("u1", "u2"), h.cache.observeList("owner", ListKeys.UNWATCHED).first()?.map { it.ratingKey })
    }

    @Test
    fun refreshRecentSkipsWhenFresh() = runTest {
        val cache = InMemoryPlexCache().apply {
            replaceList("owner", ListKeys.RECENT, listOf(plexItem("old")), now - 60_000)
            replaceList("owner", ListKeys.UNWATCHED, listOf(plexItem("old")), now - 60_000)
        }
        val h = harness(signedIn(), cache, Env().withRecentContent())
        h.repository.refreshRecent(profile, maxAgeMs = 120_000)
        assertEquals(0, h.env.recentCalls)
        assertEquals(0, h.env.unwatchedCalls)
        h.repository.refreshRecent(profile, maxAgeMs = 30_000)
        assertEquals(2, h.env.recentCalls)
        assertEquals(1, h.env.unwatchedCalls)
    }

    @Test
    fun refreshRecentListsSectionsOnce() = runTest {
        val h = harness(signedIn(), env = Env().withRecentContent())
        h.repository.refreshRecent(profile)
        assertEquals(1, h.env.sectionCalls)
    }

    @Test
    fun refreshRecentFetchesOnlyTheStaleList() = runTest {
        val cache = InMemoryPlexCache().apply {
            replaceList("owner", ListKeys.RECENT, listOf(plexItem("old")), now - 10_000)
            replaceList("owner", ListKeys.UNWATCHED, listOf(plexItem("older")), now - 60_000)
        }
        val h = harness(signedIn(), cache, Env().withRecentContent())
        h.repository.refreshRecent(profile, maxAgeMs = 30_000)
        assertEquals(0, h.env.recentCalls)
        assertEquals(1, h.env.unwatchedCalls)
        assertEquals(1, h.env.sectionCalls)
        assertEquals(listOf("old"), h.repository.recent(profile).first().map { it.ratingKey })
    }

    @Test
    fun recentRefreshFailureKeepsCache() = runTest {
        val cache = InMemoryPlexCache().apply {
            replaceList("owner", ListKeys.RECENT, listOf(plexItem("old")), 0)
            replaceList("owner", ListKeys.UNWATCHED, listOf(plexItem("older")), 0)
        }
        val env = Env().withRecentContent().apply { failure = IOException("down") }
        val h = harness(signedIn(), cache, env)
        h.repository.refreshRecent(profile, maxAgeMs = 0)
        assertEquals(listOf("old"), h.repository.recent(profile).first().map { it.ratingKey })
        assertEquals(listOf("older"), h.repository.unwatched(profile).first().map { it.ratingKey })
    }

    @Test
    fun recentIsEmptyWhenNotCachedOrSignedOut() = runTest {
        val h = harness(null)
        assertEquals(emptyList<PlexItem>(), h.repository.recent(profile).first())
        assertEquals(emptyList<PlexItem>(), h.repository.unwatched(profile).first())
    }

    @Test
    fun recentUsesProfileToken() = runTest {
        val env = Env().withRecentContent()
        val h = harness(kidAccount(), env = env)
        h.repository.refreshRecent(kid)
        assertEquals(listOf("test-server-token-2"), env.tokensUsed.distinct())
        assertEquals(listOf("m1", "e1"), h.repository.recent(kid).first().map { it.ratingKey })
    }

    @Test
    fun freshContinueSkipsFetch() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("9")), now - 30_000) }
        val h = harness(signedIn(), cache)
        h.repository.refreshContinue(profile, maxAgeMs = 60_000)
        assertEquals(0, h.env.continueCalls)
    }

    @Test
    fun staleContinueRefetches() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("9")), now - 90_000) }
        val h = harness(signedIn(), cache)
        h.repository.refreshContinue(profile, maxAgeMs = 60_000)
        assertEquals(1, h.env.continueCalls)
        assertEquals(listOf("1"), h.repository.continueWatching(profile).first().map { it.ratingKey })
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        assertEquals(lan, h.repository.serverUri.value)
    }

    @Test
    fun unreachableServerKeepsCache() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("9")), 0) }
        val env = Env()
        val h = harness(signedIn(), cache, env)
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(listOf("9"), h.repository.continueWatching(profile).first().map { it.ratingKey })
        assertEquals(PlexStatus.Unreachable, h.repository.status.value)
        assertEquals(0, env.continueCalls)
    }

    @Test
    fun unreachableServerIsNotReprobedDuringCooldown() = runTest {
        var time = now
        val env = Env()
        val h = harness(signedIn(), env = env, clock = { time })
        h.repository.refreshContinue(profile, maxAgeMs = Long.MAX_VALUE)
        val probesAfterFirst = env.probed.size
        val resourcesAfterFirst = env.resourcesCalls
        assertTrue(probesAfterFirst > 0)
        time += 29_000
        h.repository.refreshChildren("5", profile, maxAgeMs = 1)
        assertEquals(probesAfterFirst, env.probed.size)
        assertEquals(resourcesAfterFirst, env.resourcesCalls)
        time += 2_000
        h.repository.refreshChildren("6", profile, maxAgeMs = Long.MAX_VALUE)
        assertTrue(env.probed.size > probesAfterFirst)
    }

    @Test
    fun manualRefreshBypassesCooldown() = runTest {
        val env = Env()
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(profile, maxAgeMs = Long.MAX_VALUE)
        val probesAfterFirst = env.probed.size
        env.reachable += lan
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        assertTrue(env.probed.size >= probesAfterFirst)
    }

    @Test
    fun reprobesThenRediscovers() = runTest {
        val env = Env().apply {
            reachable += newLan
            resources = listOf(
                PlexResource(
                    name = "Test Server", provides = "server", owned = true, clientIdentifier = machineId,
                    connections = listOf(PlexConnection("http", "192.168.1.20", 32400, newLan, local = true)),
                ),
            )
        }
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(profile)
        assertEquals(1, env.continueCalls)
        assertEquals(1, env.resourcesCalls)
        assertTrue(env.probed.indexOf(newLan) > env.probed.indexOf(config().connections.last()))
        assertEquals(config().connections.toSet(), env.probed.take(config().connections.size).toSet())
        assertEquals(listOf(newLan), env.saved.map { it.preferredUri })
        assertEquals(newLan, h.repository.serverUri.value)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
    }

    @Test
    fun rediscoveryFailureIsUnreachable() = runTest {
        val env = Env().apply { resourcesFailure = IOException("offline") }
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(profile)
        assertEquals(PlexStatus.Unreachable, h.repository.status.value)
        assertTrue(env.saved.isEmpty())
    }

    @Test
    fun unauthorizedMarksNeedsSignInKeepsCache() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("9")), 0) }
        val env = Env().apply { reachable += lan; failure = PlexUnauthorizedException() }
        val h = harness(signedIn(), cache, env)
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status.value)
        assertEquals(listOf("9"), h.repository.continueWatching(profile).first().map { it.ratingKey })
        val requests = env.requestedUris.size
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(requests, env.requestedUris.size)
    }

    @Test
    fun newSecretsResumeAfterUnauthorized() = runTest {
        val env = Env().apply { reachable += lan; failure = PlexUnauthorizedException() }
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(profile)
        env.failure = null
        h.account.value = PlexAccount(config(), PlexSecrets("test-account-token", "other-server-token"))
        runCurrent()
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        h.repository.refreshContinue(profile)
        assertEquals(1, env.continueCalls)
    }

    @Test
    fun serverChangeClearsCache() = runTest {
        val h = harness(signedIn())
        assertEquals(0, h.cache.clearCount)
        h.account.value = PlexAccount(config("ffffffffffffffffffffffffffffffffffffffff"), secrets)
        runCurrent()
        assertEquals(1, h.cache.clearCount)
    }

    @Test
    fun serverChangedWhileProcessWasDeadClearsCache() = runTest {
        val h = harness(signedIn(), persistedMachineId = "ffffffffffffffffffffffffffffffffffffffff")
        assertEquals(1, h.cache.clearCount)
    }

    @Test
    fun serverChangeNotifiesOwnerData() = runTest {
        var notified = 0
        harness(signedIn(), persistedMachineId = "ffffffffffffffffffffffffffffffffffffffff", onServerChanged = { notified++ })
        assertEquals(1, notified)
    }

    @Test
    fun sameServerDoesNotNotifyOwnerData() = runTest {
        var notified = 0
        harness(signedIn(), persistedMachineId = machineId, onServerChanged = { notified++ })
        assertEquals(0, notified)
    }

    @Test
    fun sameServerAfterRestartKeepsCache() = runTest {
        val saved = mutableListOf<String>()
        val h = harness(signedIn(), persistedMachineId = machineId, onMachineIdSaved = { saved += it })
        assertEquals(0, h.cache.clearCount)
        assertEquals(emptyList<String>(), saved)
    }

    @Test
    fun firstSignInRemembersMachineWithoutClearing() = runTest {
        val saved = mutableListOf<String>()
        val h = harness(signedIn(), onMachineIdSaved = { saved += it })
        assertEquals(0, h.cache.clearCount)
        assertEquals(listOf(machineId), saved)
    }

    @Test
    fun explicitSignOutClearsCache() = runTest {
        val h = harness(signedIn())
        h.repository.signOut()
        assertEquals(1, h.cache.clearCount)
    }

    @Test
    fun transientNullAccountDoesNotClearCache() = runTest {
        val h = harness(signedIn())
        h.account.value = null
        runCurrent()
        assertEquals(0, h.cache.clearCount)
        assertEquals(PlexStatus.SignedOut, h.repository.status.value)
        h.account.value = signedIn()
        runCurrent()
        assertEquals(0, h.cache.clearCount)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
    }

    @Test
    fun startupDoesNotClearCache() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(plexItem("9")), 0) }
        val env = Env().apply { reachable += lan }
        val loading = kotlinx.coroutines.flow.flow<PlexAccount?> {
            kotlinx.coroutines.delay(500)
            emit(signedIn())
        }
        val repository = repositoryOver(loading, env, cache)
        runCurrent()
        repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(0, cache.clearCount)
        assertEquals(1, env.continueCalls)
        assertEquals(listOf("1"), repository.continueWatching(profile).first().map { it.ratingKey })
    }

    @Test
    fun importOtherServerWithoutSecretsNeedsSignIn() = runTest {
        val env = Env().apply { reachable += lan; failure = PlexUnauthorizedException() }
        val other = PlexAccount(config("ffffffffffffffffffffffffffffffffffffffff"), secrets)
        val h = harness(signedIn(), env = env)
        h.account.value = other
        runCurrent()
        h.repository.refreshContinue(profile)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status.value)
    }

    @Test
    fun badUriIsAFailedCandidate() = runTest {
        val env = Env().apply { reachable += lan }
        val bad = PlexAccount(PlexServerConfig(machineId, "Test Server", listOf("not a uri", lan), "not a uri"), secrets)
        val repository = repositoryOver(
            MutableStateFlow<PlexAccount?>(bad), env, InMemoryPlexCache(),
            serverFor = { uri, _ -> require(uri.startsWith("http")) { "bad uri" }; env.server(uri) },
        )
        runCurrent()
        repository.refreshContinue(profile)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, repository.status.value)
        assertEquals(listOf(lan), env.saved.map { it.preferredUri })
    }

    @Test
    fun failingSaveServerDoesNotFailTheRefresh() = runTest {
        val env = Env().apply { reachable += newLan }
        val account = PlexAccount(PlexServerConfig(machineId, "Test Server", listOf(newLan), lan), secrets)
        val repository = repositoryOver(
            MutableStateFlow<PlexAccount?>(account), env, InMemoryPlexCache(),
            saveServer = { throw IOException("disk") },
        )
        runCurrent()
        repository.refreshContinue(profile)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, repository.status.value)
    }

    @Test
    fun concurrentRefreshesFetchOnce() = runTest {
        val h = harness(signedIn())
        backgroundScope.launch { h.repository.refreshContinue(profile) }
        backgroundScope.launch { h.repository.refreshContinue(profile) }
        runCurrent()
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.env.continueCalls)
    }

    @Test
    fun librariesMergeSections() = runTest {
        val env = Env().apply {
            reachable += lan
            sections = listOf(
                PlexSection("1", PlexKind.MOVIE, "Movies"),
                PlexSection("2", PlexKind.MOVIE, "Kids"),
                PlexSection("3", PlexKind.SHOW, "Shows"),
            )
            sectionItems = mapOf(
                "1" to listOf(plexItem("a")),
                "2" to listOf(plexItem("b")),
                "3" to listOf(plexItem("s", PlexKind.SHOW)),
            )
        }
        val h = harness(signedIn(), env = env)
        h.repository.refreshLibraries(profile)
        assertEquals(listOf("a", "b"), h.repository.library(PlexKind.MOVIE, profile).first()?.map { it.ratingKey })
        assertEquals(listOf("s"), h.repository.library(PlexKind.SHOW, profile).first()?.map { it.ratingKey })
        assertEquals(1, env.sectionCalls)
    }

    @Test
    fun metadataNotFoundIsReported() = runTest {
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.library(PlexKind.MOVIE), listOf(plexItem("7")), now) }
        val env = Env().apply { reachable += lan; details = mapOf("7" to null) }
        val h = harness(signedIn(), cache, env)
        assertEquals(ItemRefresh.NotFound, h.repository.refreshItem("7", profile))
        assertEquals(emptyList<PlexItem>(), h.repository.library(PlexKind.MOVIE, profile).first())
    }

    @Test
    fun refreshItemReportsFailedWhenUnreachable() = runTest {
        val h = harness(signedIn(), env = Env())
        assertEquals(ItemRefresh.Failed, h.repository.refreshItem("7", profile))
    }

    @Test
    fun setWatchedUpdatesCache() = runTest {
        val item = plexItem("3", viewOffsetMs = 5_000)
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(item), now) }
        val h = harness(signedIn(), cache)
        assertTrue(h.repository.setWatched(item, true, profile))
        val updated = h.repository.item("3", profile).first()
        assertEquals(1, updated?.viewCount)
        assertEquals(0L, updated?.viewOffsetMs)
        assertEquals(1, h.env.setWatchedCalls)
        assertEquals(1, h.env.continueCalls)
    }

    @Test
    fun setWatchedFailureLeavesCache() = runTest {
        val item = plexItem("3", viewOffsetMs = 5_000)
        val cache = InMemoryPlexCache().apply { replaceList("owner", ListKeys.CONTINUE, listOf(item), now) }
        val h = harness(signedIn(), cache, Env())
        assertEquals(false, h.repository.setWatched(item, true, profile))
        assertEquals(5_000L, h.repository.item("3", profile).first()?.viewOffsetMs)
    }

    @Test
    fun unsyncedLibraryIsNull() = runTest {
        val h = harness(signedIn())
        assertNull(h.repository.library(PlexKind.SHOW, profile).current())
    }

    private val kid = ProfileId("p00000001")
    private val kidLink = PlexUserLink(1002, "test-uuid-2", "Test Kid", false)
    private val kidTokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")

    private fun kidAccount(tokens: PlexProfileTokens? = kidTokens) = PlexAccount(
        config(), secrets,
        links = mapOf(kid.value to kidLink),
        profileTokens = tokens?.let { mapOf(kid.value to it) }.orEmpty(),
    )

    private val session = PlexSession(1002, "Test Show", 1, 2, 600_000, 1_800_000, "Test TV", false, null)

    @Test
    fun sessionsUseAccountServerToken() = runTest {
        val env = Env().apply { reachable += lan; sessions = listOf(session) }
        val ownerTokens = PlexProfileTokens("test-uuid-3", "test-user-token-3", "test-server-token-3")
        val account = PlexAccount(
            config(), secrets,
            links = mapOf(profile.value to PlexUserLink(1003, "test-uuid-3", "Test Other", false), kid.value to kidLink),
            profileTokens = mapOf(profile.value to ownerTokens, kid.value to kidTokens),
        )
        val h = harness(account, env = env)
        assertEquals(listOf(session), h.repository.sessions())
        assertEquals(listOf("test-server-token"), env.tokensUsed.distinct())
        assertEquals(PlexStatus.Ready, h.repository.status.value)
    }

    @Test
    fun sessionsNullWhenSignedOut() = runTest {
        val h = harness(null)
        assertNull(h.repository.sessions())
        assertEquals(0, h.env.requestedUris.size)
    }

    @Test
    fun sessionsFailureIsNullAndAccountUnreachable() = runTest {
        val env = Env().apply { reachable += lan; failure = IOException("down") }
        val h = harness(signedIn(), env = env)
        assertNull(h.repository.sessions())
        assertEquals(PlexStatus.Unreachable, h.repository.status.value)
    }

    @Test
    fun sessionsRejectionDoesNotSignTheTvOut() = runTest {
        val env = Env().apply { reachable += lan; rejectedTokens += "test-server-token" }
        val h = harness(signedIn(), env = env)
        assertNull(h.repository.sessions())
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        assertEquals(PlexStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun sessionsRejectionKeepsLibrariesWorking() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(signedIn(), env = env)
        env.rejectedTokens += "test-server-token"
        assertNull(h.repository.sessions())
        env.rejectedTokens.clear()
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
    }

    @Test
    fun otherAccountCallsStillMarkNeedsSignIn() = runTest {
        val env = Env().apply { reachable += lan; rejectedTokens += "test-server-token" }
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status.value)
    }

    private val otherLink = PlexUserLink(1003, "test-uuid-5", "Test Other", false)
    private val otherTokens = PlexProfileTokens("test-uuid-5", "test-user-token-5", "test-server-token-5")

    private fun relinkedKid() = PlexAccount(
        config(), secrets,
        links = mapOf(kid.value to otherLink),
        profileTokens = mapOf(kid.value to otherTokens),
    )

    private fun seededCache() = InMemoryPlexCache().apply {
        kotlinx.coroutines.runBlocking {
            replaceList(kid.value, ListKeys.CONTINUE, listOf(plexItem("1")), now)
            replaceList(kid.value, ListKeys.library(PlexKind.MOVIE), listOf(plexItem("1")), now)
            replaceList(profile.value, ListKeys.CONTINUE, listOf(plexItem("7")), now)
        }
    }

    private suspend fun Harness.kidRows() = repository.continueWatching(kid).first().map { it.ratingKey }

    private fun managedAccount() = signedIn().copy(managedSecondary = true)

    private fun managedViewer() = managedAccount().copy(
        links = mapOf(profile.value to kidLink),
        profileTokens = mapOf(profile.value to kidTokens),
    )

    private val episode = plexItem("7", PlexKind.EPISODE).copy(parentRatingKey = "6", grandparentRatingKey = "5", index = 1)

    @Test
    fun playbackAndNextEpisodeUseTheSelectedPlexHomeViewer() = runTest {
        val h = harness(managedViewer())
        val viewer = checkNotNull(h.repository.viewer(profile).first())
        assertEquals(PlexViewer(profile, machineId, kidLink.uuid, false), viewer)
        val next = episode.copy(ratingKey = "8", index = 2)
        h.env.childrenByKey = mapOf("6" to listOf(episode, next))
        assertEquals("7", h.repository.playback("7", viewer)?.item?.ratingKey)
        assertEquals(next, h.repository.nextEpisode(episode, viewer))
        assertEquals(listOf(kidTokens.serverToken, kidTokens.serverToken), h.env.tokensUsed)
    }

    @Test
    fun playbackRecoversRejectedViewerTokenWithoutUsingAdminCredentials() = runTest {
        val h = harness(kidAccount(kidTokens.copy(serverToken = "expired")))
        h.env.rejectedTokens += "expired"
        h.env.resources = homeUserResources()
        val viewer = checkNotNull(h.repository.viewer(kid).first())
        assertEquals("7", h.repository.playback("7", viewer)?.item?.ratingKey)
        assertEquals(listOf(kidTokens.userToken), h.env.resourcesTokens)
        assertEquals(listOf("expired", kidTokens.serverToken), h.env.tokensUsed)
        assertEquals(viewer, h.repository.viewer(kid).first())
    }

    @Test
    fun relinkingDiscardsInFlightPlaybackAndNextEpisodeResults() = runTest {
        val h = harness(kidAccount())
        val viewer = checkNotNull(h.repository.viewer(kid).first())
        h.env.onRequest = { h.account.value = relinkedKid() }
        assertNull(h.repository.playback("7", viewer))
        h.env.onRequest = {}
        h.account.value = kidAccount()
        runCurrent()
        h.env.onRequest = { h.account.value = relinkedKid() }
        h.env.childrenByKey = mapOf("6" to listOf(episode, episode.copy(ratingKey = "8", index = 2)))
        assertNull(h.repository.nextEpisode(episode, viewer))
        runCurrent()
        val requestsAfterRelink = h.env.requestedUris.size
        assertNull(h.repository.playback("7", viewer))
        assertNull(h.repository.nextEpisode(episode, viewer))
        assertEquals(requestsAfterRelink, h.env.requestedUris.size)
    }

    @Test
    fun removingManagedViewerLinkBlocksPlaybackEvenWithAnOldViewer() = runTest {
        val h = harness(managedViewer())
        val viewer = checkNotNull(h.repository.viewer(profile).first())
        h.account.value = managedAccount()
        assertNull(h.repository.viewer(profile).first())
        assertNull(h.repository.playback("7", viewer))
        assertNull(h.repository.nextEpisode(episode, viewer))
        assertTrue(h.env.tokensUsed.isEmpty())
    }

    @Test
    fun managedLocalOwnerCannotSeeOrRefreshTheAccountOwnersCachedMovie() = runTest {
        val h = harness(managedAccount(), cache = seededCache())
        assertEquals(PlexStatus.NotLinked, h.repository.status(profile).first())
        assertTrue(h.repository.continueWatching(profile).first().isEmpty())
        assertNull(h.repository.item("7", profile).first())
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        h.repository.refreshLibraries(profile)
        assertTrue(h.env.tokensUsed.isEmpty())

        h.account.value = managedViewer()
        runCurrent()
        assertEquals(listOf("1"), h.repository.continueWatching(profile).first().map { it.ratingKey })
        assertEquals(listOf("test-server-token-2"), h.env.tokensUsed)

        h.account.value = managedAccount()
        runCurrent()
        assertTrue(h.repository.continueWatching(profile).first().isEmpty())
        assertEquals(1, h.env.continueCalls)
    }

    @Test
    fun managedViewerIgnoresLegacyOwnerRowsButKeepsItsOwnOfflineHistory() = runTest {
        val cache = seededCache()
        val h = harness(managedViewer(), cache)
        assertTrue(h.repository.continueWatching(profile).first().isEmpty())
        h.repository.refreshContinue(profile)
        assertEquals(listOf("test-server-token-2"), h.env.tokensUsed)
        val offline = harness(managedViewer(), cache, Env())
        assertEquals(listOf("1"), offline.repository.continueWatching(profile).first().map { it.ratingKey })
        offline.repository.refreshContinue(profile)
        assertTrue(offline.env.tokensUsed.isEmpty())
        val differentViewer = managedAccount().copy(
            links = mapOf(profile.value to otherLink),
            profileTokens = mapOf(profile.value to otherTokens),
        )
        assertTrue(harness(differentViewer, cache).repository.continueWatching(profile).first().isEmpty())
    }

    @Test
    fun lateRelatedRowsStayWithTheManagedViewerThatRequestedThem() = runTest {
        val h = harness(managedViewer())
        h.env.relatedDelayMs = 100
        h.env.related = mapOf("7" to listOf(PlexHub("movie.similar", "Similar", null, listOf(plexItem("8")))))
        val pending = launch { h.repository.related("7", profile) }
        runCurrent()
        assertEquals(1, h.env.relatedCalls)
        h.account.value = managedAccount().copy(
            links = mapOf(profile.value to otherLink),
            profileTokens = mapOf(profile.value to otherTokens),
        )
        pending.join()
        h.env.related = emptyMap()
        assertTrue(h.repository.related("7", profile).isEmpty())
        assertEquals(2, h.env.relatedCalls)
    }

    @Test
    fun unlinkedProfileCannotReadOldRowsEvenBeforeAnyLinkChange() = runTest {
        val h = harness(signedIn(), cache = seededCache())
        assertTrue(h.kidRows().isEmpty())
        assertNull(h.repository.library(PlexKind.MOVIE, kid).first())
        assertNull(h.repository.item("1", kid).first())
        assertEquals(listOf("7"), h.repository.continueWatching(profile).first().map { it.ratingKey })
    }

    @Test
    fun relinkingClearsTheProfilesCachedRows() = runTest {
        val env = Env().apply { reachable += lan; failure = IOException("down") }
        val h = harness(kidAccount(), cache = seededCache(), env = env)
        assertEquals(listOf("1"), h.kidRows())
        h.account.value = relinkedKid()
        runCurrent()
        assertEquals(emptyList<String>(), h.kidRows())
        assertNull(h.repository.library(PlexKind.MOVIE, kid).first())
        assertEquals(listOf("7"), h.repository.continueWatching(profile).first().map { it.ratingKey })
    }

    @Test
    fun unlinkingClearsTheProfilesCachedRows() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(kidAccount(), cache = seededCache(), env = env)
        h.account.value = signedIn()
        runCurrent()
        assertEquals(emptyList<String>(), h.kidRows())
        assertNull(h.repository.library(PlexKind.MOVIE, kid).first())
        assertEquals(0, env.continueCalls)
    }

    @Test
    fun relinkRefetchesEvenInsideTheMaxAge() = runTest {
        val env = Env().apply { reachable += lan; continueItems = listOf(plexItem("2")) }
        val h = harness(kidAccount(), cache = seededCache(), env = env)
        h.account.value = relinkedKid()
        runCurrent()
        assertEquals(listOf("2"), h.kidRows())
        assertEquals(listOf("test-server-token-5"), env.tokensUsed.distinct())
    }

    @Test
    fun refreshedTokensAndRenamesKeepTheCache() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(kidAccount(), cache = seededCache(), env = env)
        h.account.value = PlexAccount(
            config(), secrets,
            links = mapOf(kid.value to kidLink.copy(title = "Renamed")),
            profileTokens = mapOf(kid.value to kidTokens.copy(serverToken = "test-server-token-6")),
        )
        runCurrent()
        assertEquals(listOf("1"), h.kidRows())
        assertEquals(0, env.continueCalls)
    }

    @Test
    fun firstAccountEmissionKeepsTheCache() = runTest {
        val h = harness(kidAccount(), cache = seededCache())
        assertEquals(listOf("1"), h.kidRows())
    }

    @Test
    fun derivationFinishingAfterARelinkDoesNotSaveTheOldUsersToken() = runTest {
        val gate = CompletableDeferred<Unit>()
        val env = Env().apply { reachable += lan; resources = homeUserResources(); resourcesGate = gate }
        val h = harness(kidAccount(kidTokens.copy(serverToken = null)), env = env)
        val refresh = launch { h.repository.refreshContinue(kid, maxAgeMs = 0) }
        runCurrent()
        assertEquals(listOf("test-user-token"), env.resourcesTokens)
        h.account.value = relinkedKid()
        runCurrent()
        gate.complete(Unit)
        refresh.join()
        runCurrent()
        assertTrue(env.savedProfileTokens.isEmpty())
        assertFalse("test-server-token-2" in env.tokensUsed)
        assertEquals(PlexStatus.Ready, h.repository.status(kid).first())
    }

    @Test
    fun notLinkedProfileGetsNothing() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(signedIn(), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(0, env.requestedUris.size)
        assertEquals(PlexStatus.NotLinked, h.repository.status(kid).first())
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, h.repository.status(profile).first())
    }

    @Test
    fun rejectedUserTokenFlagsOnlyThatProfile() = runTest {
        val env = Env().apply { reachable += lan; rejectedTokens += "test-server-token-2" }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(PlexStatus.NotLinked, h.repository.status(kid).first())
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        assertEquals(PlexStatus.Ready, h.repository.status(profile).first())
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        assertEquals(1, env.continueCalls)
        val requests = env.requestedUris.size
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(requests, env.requestedUris.size)
    }

    @Test
    fun newProfileTokensClearTheRelinkFlag() = runTest {
        val env = Env().apply { reachable += lan; rejectedTokens += "test-server-token-2" }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        h.account.value = kidAccount(kidTokens.copy(serverToken = "test-server-token-3"))
        runCurrent()
        assertEquals(PlexStatus.Ready, h.repository.status(kid).first())
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(1, env.continueCalls)
    }

    private fun homeUserResources(): List<PlexResource> = Json { ignoreUnknownKeys = true }.decodeFromString(
        ListSerializer(PlexResource.serializer()),
        checkNotNull(javaClass.getResource("/plex/resources-home-user.json")).readText(),
    )

    @Test
    fun missingServerTokenDerivedFromUserToken() = runTest {
        val env = Env().apply {
            reachable += lan
            resources = homeUserResources()
        }
        val h = harness(kidAccount(kidTokens.copy(serverToken = null)), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(listOf("test-user-token"), env.resourcesTokens)
        assertEquals(listOf(kid to "test-server-token-2"), env.savedProfileTokens)
        assertEquals(listOf("test-server-token-2", "test-server-token-2"), env.tokensUsed)
        assertEquals(PlexStatus.Ready, h.repository.status(kid).first())
    }

    private suspend fun Harness.rejectAccountToken() {
        env.rejectedTokens += secrets.serverToken
        repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(PlexStatus.NeedsSignIn, repository.status.value)
    }

    @Test
    fun profileSuccessKeepsAccountNeedsSignIn() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(kidAccount(), env = env)
        h.rejectAccountToken()
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status.value)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status(profile).first())
    }

    @Test
    fun profileFailureKeepsAccountNeedsSignIn() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(kidAccount(), env = env)
        h.rejectAccountToken()
        env.failure = IOException("down")
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(PlexStatus.NeedsSignIn, h.repository.status.value)
    }

    @Test
    fun profileFailureLeavesReadyAccountStatus() = runTest {
        val env = Env().apply { reachable += lan; failure = IOException("down") }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(PlexStatus.Ready, h.repository.status.value)
    }

    @Test
    fun accountFailureStillSetsUnreachable() = runTest {
        val env = Env().apply { reachable += lan; failure = IOException("down") }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(PlexStatus.Unreachable, h.repository.status.value)
    }

    @Test
    fun rejectionAfterTokensChangedDoesNotFlagTheProfile() = runTest {
        val env = Env().apply { reachable += lan; rejectedTokens += "test-server-token-2" }
        val h = harness(kidAccount(), env = env)
        env.onRequest = {
            env.onRequest = {}
            h.account.value = kidAccount(kidTokens.copy(serverToken = "test-server-token-3"))
        }
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        runCurrent()
        assertEquals(PlexStatus.Ready, h.repository.status(kid).first())
    }

    @Test
    fun rejectedStoredTokenIsRederivedFromUserToken() = runTest {
        val env = Env().apply {
            reachable += lan
            rejectedTokens += "test-server-token-2"
            resources = homeUserResources().map { it.copy(accessToken = "test-server-token-4") }
        }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(kid, maxAgeMs = 0)
        assertEquals(listOf("test-user-token"), env.resourcesTokens)
        assertEquals(listOf(kid to "test-server-token-4"), env.savedProfileTokens)
        assertEquals(1, env.continueCalls)
        assertEquals(PlexStatus.Ready, h.repository.status(kid).first())
    }

    @Test
    fun ownerStillUsesAccount() = runTest {
        val env = Env().apply { reachable += lan }
        val h = harness(kidAccount(), env = env)
        h.repository.refreshContinue(profile, maxAgeMs = 0)
        assertEquals(listOf("test-server-token"), env.tokensUsed)
    }
    private val richDetail = PlexRichDetail(tagline = "A tagline", cast = listOf(PlexPerson("1", "Ada", "Mara", null)))

    @Test
    fun richDetailsAreKeptInMemoryAfterTheDetailsCall() = runTest {
        val h = harness(signedIn())
        h.env.details = mapOf("7" to PlexDetail(plexItem("7"), 1, emptyList(), 1, null, rich = richDetail))
        assertNull(h.repository.cachedRich("7", profile))
        h.repository.refreshItem("7", profile)
        assertEquals(richDetail, h.repository.cachedRich("7", profile))
        assertNull(h.repository.cachedRich("7", ProfileId("p00000001")))
    }

    @Test
    fun relatedRowsFillMoreHubsAndAreCached() = runTest {
        val h = harness(signedIn())
        h.env.related = mapOf(
            "7" to listOf(
                PlexHub("movie.similar", "Related Movies", null, listOf(plexItem("8"))),
                PlexHub("movie.by.actor.or.director.1.2", "Top Movies by Ada", "/library/metadata/9,10", emptyList()),
            ),
        )
        h.env.hubItems = mapOf("/library/metadata/9,10" to listOf(plexItem("9"), plexItem("10")))
        val rows = h.repository.related("7", profile)
        assertEquals(listOf(MORE_LIKE_THIS, "Top Movies by Ada"), rows.map { it.title })
        assertEquals(listOf("9", "10"), rows[1].items.map { it.ratingKey })
        assertEquals(rows, h.repository.related("7", profile))
        assertEquals(1, h.env.relatedCalls)
    }

    @Test
    fun aSlowRelatedCallGivesUpAfterTheTimeout() = runTest {
        val h = harness(signedIn())
        h.env.related = mapOf("7" to listOf(PlexHub("movie.similar", "x", null, listOf(plexItem("8")))))
        h.env.relatedDelayMs = RELATED_TIMEOUT_MS + 1_000
        assertTrue(h.repository.related("7", profile).isEmpty())
        h.env.relatedDelayMs = 0
        assertEquals(1, h.repository.related("7", profile).size)
    }

    @Test
    fun anUnreachableServerGivesNoRelatedRows() = runTest {
        val h = harness(signedIn())
        h.env.failure = IOException("down")
        assertTrue(h.repository.related("7", profile).isEmpty())
    }

    @Test
    fun failingRelatedCallsLeaveTheConnectionAlone() = runTest {
        val h = harness(signedIn())
        h.env.details = mapOf("7" to PlexDetail(plexItem("7"), 1, emptyList(), 1, null))
        h.repository.refreshItem("7", profile)
        runCurrent()
        assertEquals(PlexStatus.Ready, h.repository.status.value)
        val probes = h.env.probed.size
        val resources = h.env.resourcesCalls
        val failures = listOf(
            IOException("Plex server returned 500"),
            IOException("Plex server sent an unreadable response"),
            PlexUnauthorizedException(),
        )
        failures.forEach { failure ->
            h.env.enrichmentFailure = failure
            assertTrue(h.repository.related("7", profile).isEmpty())
            assertTrue(h.repository.collection("1", PlexTag("44", "Zoolander"), PlexKind.MOVIE, profile).isEmpty())
            runCurrent()
            assertEquals(PlexStatus.Ready, h.repository.status.value)
        }
        assertEquals(probes, h.env.probed.size)
        assertEquals(resources, h.env.resourcesCalls)
        assertTrue(h.repository.refreshItem("7", profile) is ItemRefresh.Ok)
    }

    @Test
    fun relatedRowsGiveUpOnAServerThatStallsInsideTheBudget() = runTest {
        val stalled = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
            }
            start()
        }
        try {
            val repository = repositoryOver(
                MutableStateFlow(signedIn()),
                Env().apply { reachable += lan },
                InMemoryPlexCache(),
                serverFor = { _, token ->
                    PlexServerClient(OkHttpClient(), stalled.url("/").toString().trimEnd('/'), token, { PlexHeaders("id", "1", "14", "TV") })
                },
            )
            val started = System.nanoTime()
            assertTrue(repository.related("7", profile).isEmpty())
            assertTrue(repository.collection("1", PlexTag("44", "Zoolander"), PlexKind.MOVIE, profile).isEmpty())
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            assertTrue("took $elapsedMs ms", elapsedMs < 3_000)
        } finally {
            stalled.shutdown()
        }
    }

    @Test
    fun collectionItemsComeFromTheSectionFilter() = runTest {
        val h = harness(signedIn())
        h.env.filtered = mapOf("1?collection=44" to listOf(plexItem("8"), plexItem("9")))
        val items = h.repository.collection("1", PlexTag("44", "Zoolander"), PlexKind.MOVIE, profile)
        assertEquals(listOf("8", "9"), items.map { it.ratingKey })
        assertTrue(h.repository.collection("1", PlexTag(null, "No id"), PlexKind.MOVIE, profile).isEmpty())
    }

    @Test
    fun aServerChangeForgetsTheMemoryCaches() = runTest {
        val h = harness(signedIn())
        h.env.details = mapOf("7" to PlexDetail(plexItem("7"), 1, emptyList(), 1, null, rich = richDetail))
        h.repository.refreshItem("7", profile)
        h.account.value = PlexAccount(config(machine = "f".repeat(40)), secrets)
        runCurrent()
        assertNull(h.repository.cachedRich("7", profile))
    }
}
