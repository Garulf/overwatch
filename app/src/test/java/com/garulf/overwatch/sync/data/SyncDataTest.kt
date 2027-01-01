package com.garulf.overwatch.sync.data

import android.view.KeyEvent
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.backup.FakeAppPrefStore
import com.garulf.overwatch.backup.FakePlayDefaultStore
import com.garulf.overwatch.backup.dataStore
import com.garulf.overwatch.backup.secretStore
import com.garulf.overwatch.backup.settingsStore
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.FakeLaunchDao
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.games.ArtworkSlot
import com.garulf.overwatch.games.ArtworkStore
import com.garulf.overwatch.games.GridKey
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.RecentVideoStore
import com.garulf.overwatch.youtube.history.YouTubeHistory
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.PlexConnection
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.plex.PlexPin
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.plex.PlexResource
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.PlexTvApi
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteBindingStore
import com.garulf.overwatch.remote.RemoteBindings
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.Visibility
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.sync.Agreement
import com.garulf.overwatch.sync.BINDER_LIMIT
import com.garulf.overwatch.sync.ExpiredSync
import com.garulf.overwatch.sync.HeldPeople
import com.garulf.overwatch.sync.Kind
import com.garulf.overwatch.sync.MAIN_USER
import com.garulf.overwatch.sync.ManagedPoll
import com.garulf.overwatch.sync.ManagedView
import com.garulf.overwatch.sync.PlaybackSettings
import com.garulf.overwatch.sync.PairingUi
import com.garulf.overwatch.sync.Plan
import com.garulf.overwatch.sync.Routed
import com.garulf.overwatch.sync.fitted
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdateStore
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.watchlater.WatchLaterStore
import com.garulf.overwatch.youtube.oauth.AccessGrant
import com.garulf.overwatch.youtube.oauth.DeviceCode
import com.garulf.overwatch.youtube.oauth.DevicePoll
import com.garulf.overwatch.youtube.oauth.GoogleAuthApi
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.TokenRefresh
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncDataTest {
    @get:Rule val folder = TemporaryFolder()

    private val owner = OWNER_SEED.id.value
    private val pin = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val baby = ProfileId("p12345678")
    private val other = ProfileId("pfedcba98")
    private val home = Binding(
        RemoteModel.ONN, RemoteButton.HOME, RemoteKey("", KeyEvent.KEYCODE_HOME, 102), RemoteAction.MENU,
    )

    private inner class Tv(val name: String) : RemoteBindingStore {
        val prefs = dataStore(folder.root, "$name-settings")
        val settings = settingsStore(prefs)
        val secrets = secretStore(dataStore(folder.root, "$name-secrets"))
        val apps = FakeAppPrefStore()
        val defaults = FakePlayDefaultStore()
        val library = dataStore(folder.root, "$name-library")
        val artwork = ArtworkStore(library)
        val watchLater = WatchLaterStore(library)
        val launches = FakeLaunchDao()
        val history = YouTubeHistory(folder.root.resolve("$name-history"))
        var now = 100_000L
        val videos = RecentVideoStore(library, history) { now }
        val updates = UpdateStore(dataStore(folder.root, "$name-updates"))
        var remotes = RemoteBindings()
        var journal: String? = null
        var heldStore: String? = null
        val held = HeldPeople({ heldStore }, { heldStore = it })
        var sync = newSync()

        override fun snapshot() = remotes

        override fun applySync(before: RemoteBindings, after: RemoteBindings) {
            assertEquals(remotes, before)
            remotes = after
        }

        fun newSync(google: GoogleAuthApi? = FakeGoogle) = SyncData(
            settings, secrets, apps, defaults, artwork, watchLater, launches, videos, { journal }, { journal = it }, FakePlex, google,
            remotes = this, updates = updates, held = held,
        )

        suspend fun mainReply() = ManagedView().withMainSettings(
            settings.settingsForUsers.first(), true, updates.prefs.first(), PlaybackSettings(false, true, false),
        ).fitted().second

        suspend fun send(peer: Tv) = sync.export(peer.name, setOf(owner), true)

        suspend fun receive(
            peer: Tv,
            payload: String,
            setup: SyncPreference = SyncPreference.MERGE,
            choice: SyncChoice? = null,
        ) = sync.receive(peer.name, payload, mapOf(owner to owner), true, setup, choice = choice)

        suspend fun signIn(token: String) {
            secrets.setYouTubeClient(GoogleOAuthClient("test", "test-secret"))
            secrets.updateYouTubeAccounts { mapOf(owner to YouTubeAccount(token, "Test")) }
        }

        suspend fun updatePin(value: String?) = settings.updateProfiles { list -> list.map { it.copy(pinHash = value) } }
    }

    private fun test(body: suspend (Tv, Tv) -> Unit) {
        runBlocking { body(Tv("bedroom"), Tv("living")) }
    }

    private suspend fun pair(a: Tv, b: Tv) {
        assertTrue(b.receive(a, a.send(b), SyncPreference.REMOTE).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
    }

    private val cdn = "https://cdn2.steamgriddb.com"
    private val cover = "$cdn/grid/cover.png"
    private val header = "$cdn/grid/header.png"

    private fun library(games: Int) = buildMap {
        for (game in 1..games) {
            for (kind in GridKind.entries) {
                val file = game.toString(16).padStart(32, '0')
                put(ArtworkSlot("steam:$game", kind), "$cdn/${kind.path}/$file.png")
            }
        }
    }

    @Test
    fun largeLibraryKeepsProfilesAndPinsInEveryPageAndResetsBeyondTheFirstPage() = test { a, b ->
        a.apps.prefs = listOf(AppPref(owner, "org.example.app", true, false, 0))
        val legacy = a.send(b)
        val choices = library(1250)
        a.artwork.applySync(OWNER_SEED.id, emptyMap(), choices)
        val first = a.send(b)
        assertEquals(first, a.sync.export("third", setOf(owner), true))
        val second = a.send(b)
        assertNotEquals(first, second)
        assertEquals(MAX_GROUP_FIELDS, Json.decodeFromString<SyncPacket>(first).groups.getValue(owner).size)
        for (payload in listOf(first, second)) {
            assertTrue(payload.length <= MAX_PAYLOAD)
            assertEquals(SCHEMA, Json.decodeFromString<SyncPacket>(payload).schema)
            assertEquals(OWNER_SEED, b.sync.inspectProfiles(payload).single())
            assertTrue(b.receive(a, payload, SyncPreference.REMOTE).isEmpty())
            assertEquals(a.apps.prefs, b.apps.prefs)
        }
        b.receive(a, legacy, SyncPreference.REMOTE)
        assertEquals(choices, b.artwork.snapshot(setOf(owner)).getValue(owner))

        val last = choices.keys.maxBy { it.key }
        a.artwork.set(OWNER_SEED.id, last.item, last.kind, null)
        a.sync = a.newSync()
        b.receive(a, a.send(b))
        assertEquals(choices, b.artwork.snapshot(setOf(owner)).getValue(owner))
        b.receive(a, a.send(b))
        b.sync = b.newSync()
        b.receive(a, second)
        assertEquals(choices - last, b.artwork.snapshot(setOf(owner)).getValue(owner))
    }

    @Test
    fun managedLibraryAndResetsFitBothDirectionsOfTheBridgeAlongsideRoutedData() = test { separate, main ->
        main.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        val restored = Tv("restored")
        val choices = library(250)
        separate.artwork.applySync(OWNER_SEED.id, emptyMap(), choices)
        separate.apps.prefs = listOf(AppPref(owner, "org.example.app", true, false, 0))
        suspend fun exchange() {
            val personal = separate.sync.export(MAIN_USER, setOf(owner), false, personalOnly = true)
            val direct = separate.sync.export("peer/route", setOf(owner), false, personalOnly = true)
            val routed = listOf(Routed("peer", Kind.PERSONAL, direct, "route"))
            val (poll, request) = ManagedPoll(true, routed, personal = personal).fitted()
            assertTrue(request.length <= BINDER_LIMIT)
            assertEquals(personal, poll.personal)
            val held = main.sync.holdPersonal(baby.value, personal)
            val (view, response) = ManagedView(incoming = routed, held = held).fitted()
            assertTrue(response.length <= BINDER_LIMIT)
            assertEquals(held, view.held)
            restored.sync.receive(MAIN_USER, held, mapOf(owner to owner), false, personalOnly = true)
            assertEquals(separate.apps.prefs, restored.apps.prefs)
        }
        repeat(6) { exchange() }
        assertEquals(choices, restored.artwork.snapshot(setOf(owner)).getValue(owner))
        val reset = choices.keys.maxBy { it.key }
        separate.artwork.set(OWNER_SEED.id, reset.item, reset.kind, null)
        repeat(6) { exchange() }
        assertEquals(choices - reset, restored.artwork.snapshot(setOf(owner)).getValue(owner))
        assertTrue(main.artwork.snapshot(setOf(baby.value)).getValue(baby.value).isEmpty())
    }

    @Test
    fun artworkFollowsOnlyLinkedProfilesWithoutSharingSettingsOrRequiringAKey() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") + OWNER_SEED.copy(id = other, name = "B") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.secrets.setGridApiKey(GridKey("private-grid-key"))
        a.artwork.set(OWNER_SEED.id, "app:owner", GridKind.COVER, header)
        a.artwork.set(other, "app:unlinked", GridKind.COVER, header)
        a.artwork.set(baby, "app:org.example.tv", GridKind.HEADER, header)
        a.artwork.set(baby, "hostapp:ポータル-2", GridKind.COVER, cover)
        b.artwork.set(other, "steam:620", GridKind.LOGO, "$cdn/logo/portal.png")
        val payload = a.sync.export(b.name, setOf(baby.value), false)
        assertFalse(payload.contains("private-grid-key"))
        assertFalse(payload.contains("app:owner"))
        assertFalse(payload.contains("app:unlinked"))
        assertFalse(a.mainReply().contains(cdn))
        assertFalse(a.journal!!.contains(cdn))
        b.sync.receive(a.name, payload, mapOf(other.value to baby.value), false, SyncPreference.REMOTE)
        val received = b.artwork.observe(other).first()
        assertEquals(header, received["app:org.example.tv"]?.get(GridKind.HEADER))
        assertEquals(cover, received["hostapp:ポータル-2"]?.get(GridKind.COVER))
        assertEquals("$cdn/logo/portal.png", received["steam:620"]?.get(GridKind.LOGO))
        assertTrue(b.artwork.observe(OWNER_SEED.id).first().isEmpty())
        assertNull(b.secrets.gridApiKey.first())
    }

    @Test
    fun artworkSlotsMergeIndependentlyAndResetSurvivesRestartAndReplay() = test { a, b ->
        val profile = OWNER_SEED.id
        val game = "steam:620"
        a.artwork.set(profile, game, GridKind.COVER, cover)
        a.artwork.set(profile, game, GridKind.HEADER, header)
        pair(a, b)
        val stale = a.send(b)
        a.artwork.set(profile, game, GridKind.COVER, null)
        a.artwork.set(profile, "app:other", GridKind.COVER, cover)
        b.artwork.set(profile, game, GridKind.HEADER, "$cdn/grid/new.png")
        b.artwork.set(profile, game, GridKind.HERO, "$cdn/hero/new.png")
        val left = a.send(b)
        val right = b.send(a)
        a.receive(b, right)
        b.receive(a, left)
        b.sync = b.newSync()
        b.receive(a, stale)
        val expected = mapOf(
            game to mapOf(GridKind.HEADER to "$cdn/grid/new.png", GridKind.HERO to "$cdn/hero/new.png"),
            "app:other" to mapOf(GridKind.COVER to cover),
        )
        assertEquals(expected, a.artwork.observe(profile).first())
        assertEquals(expected, b.artwork.observe(profile).first())
    }

    @Test
    fun concurrentArtworkResetAndReplacementConvergeWithoutAPageDependentReview() = test { a, b ->
        a.journal = Json.encodeToString(Journal(her))
        b.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000001"))
        val slot = ArtworkSlot("steam:620", GridKind.COVER)
        val key = ARTWORK + slot.key
        fun field(payload: String) = Json.decodeFromString<SyncPacket>(payload).groups.getValue(owner).getValue(key)
        a.artwork.set(OWNER_SEED.id, slot.item, slot.kind, cover)
        pair(a, b)
        a.artwork.set(OWNER_SEED.id, slot.item, slot.kind, null)
        b.artwork.set(OWNER_SEED.id, slot.item, slot.kind, header)
        val reset = a.send(b)
        val replacement = b.send(a)
        assertTrue(a.receive(b, replacement).isEmpty())
        assertTrue(b.receive(a, reset).isEmpty())
        val joined = field(a.send(b))
        assertNull(joined.value)
        assertEquals(joined, field(b.send(a)))
        assertTrue(joined.version.includes(field(reset).version))
        assertTrue(joined.version.includes(field(replacement).version))
        b.sync = b.newSync()
        assertTrue(b.receive(a, replacement).isEmpty())
        assertTrue(b.artwork.observe(OWNER_SEED.id).first().isEmpty())
    }

    @Test
    fun firstArtworkPageAndLaterPagesUseTheSameTieBreaker() {
        val key = ARTWORK + "COVER:app:tv"
        val left = Field(cover, Version.first(her))
        val right = Field(header, Version.first("00000000-0000-0000-0000-000000000001"))
        val first = reconcile(key, left, right, SyncPreference.REMOTE)
        val later = reconcile(key, right, left)
        assertEquals(cover, first?.value)
        assertEquals(first, later)
    }

    @Test
    fun expiredConnectionCannotCommitArtworkAfterTheInitialCheck() = test { a, b ->
        a.artwork.set(OWNER_SEED.id, "app:tv", GridKind.COVER, cover)
        val payload = a.send(b)
        var connected = true
        val error = runCatching {
            b.sync.receive(a.name, payload, mapOf(owner to owner), true) {
                if (!connected) throw ExpiredSync()
                connected = false
            }
        }.exceptionOrNull()
        assertTrue(error is ExpiredSync)
        assertTrue(b.artwork.observe(OWNER_SEED.id).first().isEmpty())
        assertNull(b.journal)
        assertTrue(b.receive(a, payload).isEmpty())
        assertEquals(cover, b.artwork.observe(OWNER_SEED.id).first()["app:tv"]?.get(GridKind.COVER))
    }

    @Test
    fun missingArtworkFromAnOlderPeerDoesNotResetAnExistingChoice() = test { a, b ->
        fun art(packet: String) = Json.decodeFromString<SyncPacket>(packet).groups.getValue(owner)
            .filterKeys { it.startsWith(ARTWORK) }
        a.artwork.set(OWNER_SEED.id, "app:tv", GridKind.COVER, cover)
        val sent = a.send(b)
        val legacy = b.send(a)
        a.receive(b, legacy, SyncPreference.REMOTE)
        assertEquals(cover, a.artwork.observe(OWNER_SEED.id).first()["app:tv"]?.get(GridKind.COVER))
        assertEquals(art(sent), art(a.send(b)))
    }

    @Test
    fun invalidStoredUrlIsNeitherSharedNorMistakenForAReset() = test { a, b ->
        val key = stringPreferencesKey("5:owner:COVER:app:tv")
        a.library.edit { it[key] = cover }
        pair(a, b)
        a.library.edit { it[key] = "$cover?token=private" }
        val payload = a.send(b)
        assertFalse(payload.contains("private"))
        assertFalse(payload.contains(ARTWORK))
        b.receive(a, payload)
        assertEquals(cover, b.artwork.observe(OWNER_SEED.id).first()["app:tv"]?.get(GridKind.COVER))
        a.artwork.set(OWNER_SEED.id, "app:tv", GridKind.COVER, null)
        b.receive(a, a.send(b))
        assertTrue(b.artwork.observe(OWNER_SEED.id).first().isEmpty())
    }

    @Test
    fun managedArtworkAndResetsPassThroughTheHeldCopyUntilProfileDeletion() = test { main, peer ->
        main.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        peer.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        val separate = Tv("separate")
        val linked = mapOf(baby.value to other.value)
        val managed = setOf(baby.value)
        val game = "steam:620"
        main.watchLater.set(baby, "youtube/12345678901", "Local", 1)
        main.artwork.set(baby, "app:local", GridKind.HEADER, header)
        main.sync.export(peer.name, managed, false)
        peer.artwork.set(other, game, GridKind.COVER, cover)
        val payload = peer.sync.export(main.name, setOf(other.value), false)
        main.sync.receive(peer.name, payload, linked, false, managedIds = managed)
        assertFalse(game in main.artwork.observe(baby).first())
        suspend fun personal() = separate.sync.export(MAIN_USER, setOf(owner), false, personalOnly = true)
        val reply = main.sync.holdPersonal(baby.value, personal())
        separate.sync.receive(MAIN_USER, reply, mapOf(owner to owner), false, personalOnly = true)
        assertEquals(cover, separate.artwork.observe(OWNER_SEED.id).first()[game]?.get(GridKind.COVER))
        separate.artwork.set(OWNER_SEED.id, game, GridKind.COVER, null)
        main.sync.holdPersonal(baby.value, personal())
        val reset = main.sync.export(peer.name, managed, false, managed)
        assertFalse(reset.contains("app:local"))
        peer.sync.receive(main.name, reset, mapOf(other.value to baby.value), false)
        assertTrue(peer.artwork.observe(other).first().isEmpty())

        assertTrue(main.journal!!.contains(WATCH_LATER))
        main.sync.forgetLibrary(baby)
        assertTrue(main.watchLater.observe(baby).first().isEmpty())
        assertFalse(main.journal!!.contains(WATCH_LATER))
        main.settings.updateProfiles { list -> list.filterNot { it.id == baby } }
        main.sync.receive(peer.name, payload, linked, false, managedIds = managed)
        assertTrue(runCatching { main.sync.holdPersonal(baby.value, personal()) }.isFailure)
        assertTrue(main.artwork.observe(baby).first().isEmpty())
        assertTrue(main.held.fields(baby.value).isEmpty())
        assertFalse(main.journal!!.contains(ARTWORK))
    }

    @Test
    fun untrustedArtworkNeverReplacesLocalChoicesOrEntersManagedStorage() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        a.artwork.set(OWNER_SEED.id, "app:tv", GridKind.COVER, cover)
        val fields = mapOf(
            "COVER:app:tv" to "$cover?token=private",
            "HEADER:app:tv" to "https://user:password@cdn2.steamgriddb.com/grid/a.png",
            "LOGO:app:tv" to "https://cdn2.steamgriddb.com.example.org/logo/a.png",
            "HERO:app:tv" to "file:///private/a.png",
            "COVER:steam:1" to "data:image/png;base64,abcd",
            "COVER:steam:2" to "$cdn/grid/${"a".repeat(2048)}.png",
            "COVER:steam:0" to cover,
            "COVER:steam:01" to cover,
            "COVER:app:../other" to cover,
            "COVER:hostapp:" to cover,
            "COVER:hostapp:${"x".repeat(512)}" to cover,
            "HEADER:plex:1" to cover,
            "NEW_KIND:app:tv" to cover,
            "HEADER:app:valid" to header,
        ).mapKeys { ARTWORK + it.key }.mapValues { Field(it.value, Version.first(her)) }
        fun packet(personal: Boolean) = Json.encodeToString(SyncPacket(SCHEMA, mapOf(owner to fields), emptySet(), personal))
        a.receive(b, packet(false), SyncPreference.REMOTE)
        assertEquals(
            mapOf("app:tv" to mapOf(GridKind.COVER to cover), "app:valid" to mapOf(GridKind.HEADER to header)),
            a.artwork.observe(OWNER_SEED.id).first(),
        )
        a.sync.holdPersonal(baby.value, packet(true))
        assertEquals(setOf(ARTWORK + "HEADER:app:valid"), a.held.fields(baby.value).keys)
        a.artwork.set(OWNER_SEED.id, "app:invalid/item", GridKind.COVER, cover)
        assertFalse(a.send(b).contains("invalid/item"))
    }

    @Test
    fun linkedPeopleMergeIndividualSavesAndDoNotResurrectRemovals() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        val movie = "movie/${"a".repeat(64)}/23"
        val video = "youtube/aBCdEf01234"
        val linked = mapOf(other.value to baby.value)
        suspend fun fromA() = a.sync.export(b.name, setOf(baby.value), shareSettings = false)
        suspend fun receiveAtB(payload: String) = b.sync.receive(a.name, payload, linked, shareSettings = false)
        a.watchLater.set(OWNER_SEED.id, "youtube/98765432100", "Private", 1)
        a.watchLater.set(baby, movie, "Movie", 2)
        b.watchLater.set(other, video, "Video", 3)
        val original = fromA()
        assertFalse(original.contains("Private"))
        receiveAtB(original)
        val both = mapOf(movie to SavedTitle("Movie", 2), video to SavedTitle("Video", 3))
        assertEquals(both, b.watchLater.observe(other).first())
        assertTrue(b.watchLater.observe(OWNER_SEED.id).first().isEmpty())
        b.watchLater.set(other, movie, null)
        a.sync.receive(b.name, b.sync.export(a.name, linked.keys, false), mapOf(baby.value to other.value), false)
        assertEquals(both - movie, a.watchLater.observe(baby).first())
        b.sync = b.newSync()
        receiveAtB(original)
        assertEquals(both - movie, b.watchLater.observe(other).first())
        a.watchLater.set(baby, movie, "Added back", 4)
        receiveAtB(fromA())
        assertEquals("Added back", b.watchLater.observe(other).first().getValue(movie).title)
    }

    @Test
    fun unreadableWatchLaterAfterSyncCannotSendRemovals() = test { a, b ->
        val key = "youtube/1234567890a"
        val saved = mapOf(key to SavedTitle("Video", 1))
        a.watchLater.set(OWNER_SEED.id, key, "Video", 1)
        pair(a, b)
        assertEquals(saved, b.watchLater.observe(OWNER_SEED.id).first())
        val pref = stringPreferencesKey("watchLater:$owner")
        val original = requireNotNull(a.library.data.first()[pref])
        val journal = a.journal

        a.library.edit { it[pref] = original.dropLast(1) }
        assertTrue(runCatching { a.send(b) }.exceptionOrNull() is IOException)
        assertEquals(journal, a.journal)
        assertTrue(runCatching { a.receive(b, b.send(a)) }.exceptionOrNull() is IOException)
        assertEquals(journal, a.journal)
        a.library.edit { it[pref] = original }
        assertTrue(b.receive(a, a.send(b)).isEmpty())
        assertEquals(saved, b.watchLater.observe(OWNER_SEED.id).first())
    }

    @Test
    fun simultaneousSavesCombineWithoutASettingsReviewAndAConcurrentRemovalWins() = test { a, b ->
        val key = "youtube/1234567890a"
        a.watchLater.set(OWNER_SEED.id, key, "Earlier", 1)
        b.watchLater.set(OWNER_SEED.id, key, "Later", 2)
        val first = a.send(b)
        val second = b.send(a)
        assertTrue(a.receive(b, second).isEmpty())
        assertTrue(b.receive(a, first).isEmpty())
        val expected = mapOf(key to SavedTitle("Later", 2))
        assertEquals(expected, a.watchLater.observe(OWNER_SEED.id).first())
        assertEquals(expected, b.watchLater.observe(OWNER_SEED.id).first())
        a.watchLater.set(OWNER_SEED.id, key, null)
        b.watchLater.set(OWNER_SEED.id, key, null)
        b.watchLater.set(OWNER_SEED.id, key, "Another save", 3)
        val remove = a.send(b)
        val save = b.send(a)
        assertTrue(a.receive(b, save).isEmpty())
        assertTrue(b.receive(a, remove).isEmpty())
        assertTrue(a.watchLater.observe(OWNER_SEED.id).first().isEmpty())
        assertTrue(b.watchLater.observe(OWNER_SEED.id).first().isEmpty())
    }

    @Test
    fun separateAndroidUsersKeepWatchLaterInTheHeldCopy() = test { a, b ->
        val key = "youtube/1234567890_"
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        a.watchLater.set(OWNER_SEED.id, key, "Saved", 1)
        suspend fun sendPersonal() = a.sync.export(MAIN_USER, setOf(owner), false, personalOnly = true)
        b.sync.holdPersonal(baby.value, sendPersonal())
        val held = b.sync.export(a.name, setOf(baby.value), false, managedIds = setOf(baby.value))
        assertTrue(held.contains(WATCH_LATER + key))
        assertTrue(b.watchLater.observe(baby).first().isEmpty())
        a.watchLater.set(OWNER_SEED.id, key, null)
        b.sync.holdPersonal(baby.value, sendPersonal())
        assertNull(b.held.fields(baby.value).getValue(WATCH_LATER + key).field.value)
    }

    @Test
    fun invalidWatchLaterFieldsCannotOverwriteOrIntroduceSavedTitles() = test { a, b ->
        val key = "youtube/1234567890_"
        val valid = Json.encodeToString(SavedTitle("Saved", 1))
        assertTrue(validDynamic(WATCH_LATER + key, null, null))
        assertFalse(validDynamic(WATCH_LATER + "youtube/../../bad", valid, null))
        assertFalse(validDynamic(WATCH_LATER + "episode/${"b".repeat(64)}/1", valid, null))
        assertFalse(validDynamic(WATCH_LATER + "movie/server/23", valid, null))
        assertFalse(validDynamic(WATCH_LATER + key, valid.replace("Saved", "https://private"), null))
        assertFalse(validDynamic(WATCH_LATER + key, valid.replace("Saved", "a".repeat(241)), null))
        assertFalse(validDynamic(WATCH_LATER + key, valid.replace("1", "-1"), null))
        b.watchLater.set(OWNER_SEED.id, key, "Original", 1)
        val fake = Field(valid.dropLast(1) + ""","url":"https://private"}""", Version.first(Journal().origin))
        val packet = SyncPacket(SCHEMA, mapOf(owner to mapOf(WATCH_LATER + key to fake)), emptySet(), false)
        b.receive(a, Json.encodeToString(packet), SyncPreference.REMOTE)
        assertEquals(mapOf(key to SavedTitle("Original", 1)), b.watchLater.observe(OWNER_SEED.id).first())
    }

    private val clip = YouTubeVideo("aBCdEf01234", ChannelId(""), "Channel", "A video", 0)

    @Test
    fun confirmedYouTubeProgressReachesOnlyTheLinkedShelfAndClearingSurvivesReplay() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.history.setEnabled(baby, true)
        a.history.record(baby, HistoryEntry(clip, 18_000, 90_000, 80_000))
        a.videos.launched(OWNER_SEED.id, clip.copy(title = "Private"), 99_000)
        suspend fun send() = a.sync.export(b.name, setOf(baby.value), false)
        suspend fun receive(raw: String) = b.sync.receive(a.name, raw, mapOf(other.value to baby.value), false)
        val first = send()
        assertFalse("Private" in first)
        assertFalse(clip.title in a.mainReply())
        assertFalse(clip.title in a.journal!!)
        assertTrue(receive(first).isEmpty())
        val video = b.videos.observe(other).first().single()
        assertEquals(clip.title, video.title)
        assertEquals(18_000L, video.positionMs)
        assertTrue(b.videos.observe(OWNER_SEED.id).first().isEmpty())
        assertTrue(b.history.current(other).entries.isEmpty())
        assertFalse(b.history.current(other).enabled)
        assertTrue(b.launches.rows.value.isEmpty())
        assertFalse(clip.title in b.sync.export("another", setOf(other.value), false))

        a.history.record(baby, HistoryEntry(clip, 42_000, 90_000, 90_000))
        receive(send())
        b.sync = b.newSync()
        receive(first)
        assertEquals(42_000L, b.videos.observe(other).first().single().positionMs)
        a.history.clear(baby)
        receive(send())
        receive(first)
        assertTrue(b.videos.observe(other).first().isEmpty())
    }

    @Test
    fun youtubeLaunchesAndProgressCrossTheSeparateUserBridge() = test { separate, main ->
        main.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        val peer = Tv("third")
        peer.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        suspend fun exchange() = main.sync.holdPersonal(
            baby.value, separate.sync.export(MAIN_USER, setOf(owner), false, personalOnly = true),
        )
        val linked = mapOf(baby.value to other.value)
        separate.videos.launched(OWNER_SEED.id, clip, 50_000)
        exchange()
        val sent = main.sync.export(peer.name, linked.keys, false, linked.keys)
        peer.sync.receive(main.name, sent, mapOf(other.value to baby.value), false)
        assertEquals(clip.videoId, peer.videos.observe(other).first().single().id)
        peer.history.setEnabled(other, true)
        peer.history.record(other, HistoryEntry(clip, 30_000, 80_000, 60_000))
        val reply = peer.sync.export(main.name, setOf(other.value), false)
        main.sync.receive(peer.name, reply, linked, false, managedIds = linked.keys)
        separate.sync.receive(MAIN_USER, exchange(), mapOf(owner to owner), false, personalOnly = true)
        assertEquals(30_000L, separate.videos.observe(OWNER_SEED.id).first().single().positionMs)
        assertTrue(main.videos.observe(baby).first().isEmpty())
        main.sync.forgetLibrary(baby)
        assertTrue(main.held.fields(baby.value).isEmpty())
        peer.sync.forgetLibrary(other)
        assertTrue(peer.videos.observe(other).first().isEmpty())
    }

    @Test
    fun recentYouTubeSyncLimitsTheWindowAndRejectsInvalidSnapshots() = test { a, b ->
        repeat(12) { i ->
            a.videos.launched(OWNER_SEED.id, clip.copy(videoId = i.toString().padStart(11, '0')), 50_000L + i)
        }
        val sent = a.send(b)
        b.receive(a, sent)
        val list = b.videos.observe(OWNER_SEED.id).first()
        assertEquals(10, list.size)
        assertEquals(50_011L, list.first().at)
        val packet = Json.decodeFromString<SyncPacket>(sent)
        val (key, field) = packet.groups.getValue(owner).entries.single { it.key.startsWith(RECENT_VIDEOS) }
        assertTrue(validDynamic(key, field.value, null))
        val invalid = listOf(
            """[{"id":"../bad","at":1,"title":"Video"}]""",
            """[{"id":"aBCdEf01234","at":1,"title":"https://example.org"}]""",
            """[{"id":"aBCdEf01234","at":1,"title":"Title","durationMs":42,"positionMs":43}]""",
            "null",
        )
        for (raw in invalid) assertFalse(validDynamic(key, raw, null))
        b.videos.clear(OWNER_SEED.id)
        a.now += 100
        b.now = a.now
        a.videos.launched(OWNER_SEED.id, clip, a.now)
        b.receive(a, a.send(b))
        assertEquals(clip.videoId, b.videos.observe(OWNER_SEED.id).first().single().id)
        a.now += 8 * 24 * 60 * 60_000L
        b.receive(a, a.send(b))
        assertTrue(b.videos.observe(OWNER_SEED.id).first().isEmpty())
    }

    @Test
    fun lastOpenedTimesFollowLinkedPeopleWhileCountsStayOnEachTv() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.launches.recordLaunch(owner, "app:org.example.private", 5)
        a.launches.recordLaunch(baby.value, "app:org.example.films", 10)
        a.launches.recordLaunch(baby.value, "steam:440", 20)
        b.launches.recordLaunch(other.value, "steam:440", 30)
        b.launches.recordLaunch(other.value, "youtube:aBCdEf01234", 40)
        val toA = mapOf(baby.value to other.value)
        val toB = mapOf(other.value to baby.value)
        val sent = a.sync.export(b.name, toA.keys, false)
        assertFalse(sent.contains("private"))
        b.sync.receive(a.name, sent, toB, false)
        a.sync.receive(b.name, b.sync.export(a.name, toB.keys, false), toA, false)
        assertEquals(
            setOf(
                LaunchStat(other.value, "app:org.example.films", 10, 0),
                LaunchStat(other.value, "steam:440", 30, 1),
                LaunchStat(other.value, "youtube:aBCdEf01234", 40, 1),
            ),
            b.launches.rows.value.toSet(),
        )
        assertEquals(
            setOf(
                LaunchStat(baby.value, "app:org.example.films", 10, 1),
                LaunchStat(baby.value, "steam:440", 30, 1),
                LaunchStat(baby.value, "youtube:aBCdEf01234", 40, 0),
            ),
            a.launches.rows.value.filter { it.profileId == baby.value }.toSet(),
        )

        b.launches.recordLaunch(other.value, "app:org.example.films", 50)
        a.sync.receive(b.name, b.sync.export(a.name, toB.keys, false), toA, false)
        assertEquals(LaunchStat(baby.value, "app:org.example.films", 50, 1), a.launches.latest(baby.value))
        b.sync.receive(a.name, sent, toB, false)
        assertEquals(LaunchStat(other.value, "app:org.example.films", 50, 1), b.launches.latest(other.value))
    }

    @Test
    fun latestLaunchWinsTheFirstSyncAndExchangesSettle() = test { a, b ->
        a.launches.recordLaunch(owner, "app:org.example.app", 10)
        b.launches.recordLaunch(owner, "app:org.example.app", 20)
        pair(a, b)
        assertEquals(20L, a.launches.latest(owner)?.lastLaunchedAt)
        assertEquals(20L, b.launches.latest(owner)?.lastLaunchedAt)
        assertTrue(b.receive(a, a.send(b)).isEmpty())
        val settled = a.send(b)
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertEquals(settled, a.send(b))
    }

    @Test
    fun losingLaunchTimesRestoresThemInsteadOfClearingTheOtherTv() = test { a, b ->
        a.launches.recordLaunch(owner, "app:org.example.app", 10)
        pair(a, b)
        a.launches.deleteProfile(owner)
        assertTrue(b.receive(a, a.send(b)).isEmpty())
        assertEquals(10L, b.launches.latest(owner)?.lastLaunchedAt)
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertEquals(LaunchStat(owner, "app:org.example.app", 10, 0), a.launches.latest(owner))
    }

    @Test
    fun onlyTheNewestLaunchesSyncAndTheJournalForgetsTheRest() = test { a, b ->
        val key = LAUNCH + "steam:1"
        fun Tv.recorded() = Json.decodeFromString<Journal>(requireNotNull(journal)).records.getValue(owner).keys
        for (game in 1..MAX_SYNCED_LAUNCHES) a.launches.recordLaunch(owner, "steam:$game", game.toLong())
        a.send(b)
        assertTrue(key in a.recorded())
        a.launches.recordLaunch(owner, "steam:9999", 9999)
        val sent = Json.decodeFromString<SyncPacket>(a.send(b)).groups.getValue(owner).keys.filter { it.startsWith(LAUNCH) }
        assertEquals(MAX_SYNCED_LAUNCHES, sent.size)
        assertFalse(key in sent)
        assertFalse(key in a.recorded())
    }

    @Test
    fun separateAndroidUsersShareLaunchesThroughTheHeldCopy() = test { a, b ->
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        suspend fun hold() = b.sync.holdPersonal(
            baby.value, a.sync.export(MAIN_USER, setOf(owner), false, personalOnly = true),
        )
        a.launches.recordLaunch(owner, "app:org.example.app", 10)
        hold()
        assertTrue(b.launches.rows.value.isEmpty())
        assertTrue(b.sync.export("third", setOf(baby.value), false, setOf(baby.value)).contains(LAUNCH + "app:org.example.app"))

        val third = Tv("third")
        third.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        third.launches.recordLaunch(other.value, "app:org.example.app", 30)
        val links = mapOf(baby.value to other.value)
        b.sync.receive("third", third.sync.export(b.name, setOf(other.value), false), links, false, managedIds = links.keys)
        a.sync.receive(MAIN_USER, hold(), mapOf(owner to owner), false, personalOnly = true)
        assertEquals(LaunchStat(owner, "app:org.example.app", 30, 1), a.launches.latest(owner))
    }

    @Test
    fun launchFieldsAreScopedToThePlexServerAndValidated() {
        val plex = requireNotNull(launchField("plex:23", "server"))
        assertNull(launchField("plex:23", null))
        assertTrue(validDynamic(plex, "10", "server"))
        assertFalse(validDynamic(plex, "10", "another"))
        assertFalse(validDynamic(LAUNCH + "plex:23", "10", "server"))
        assertTrue(validDynamic(LAUNCH + "hostapp:some-game", "10", null))
        for (value in listOf(null, "", "0", "-1", "+1", "01", "soon", "253402300800000")) {
            assertFalse(validDynamic(LAUNCH + "app:org.example.app", value, null))
        }
        for (item in listOf("app:../bad", "steam:0", "youtube:short", "other:1", "steam:owned:1")) {
            assertFalse(validDynamic(LAUNCH + item, "10", null))
        }
    }

    @Test
    fun upgradesPreserveBindingsAndAllowIndependentEditsToPermissionAndButtons() = test { a, b ->
        a.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000001"))
        b.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000002"))
        val existing = RemoteBindings(owner = listOf(home), allowOverrides = true)
        a.remotes = existing
        val populated = a.send(b)
        val empty = b.send(a)
        a.receive(b, empty)
        b.receive(a, populated)
        assertEquals(existing, a.remotes)
        assertEquals(existing, b.remotes)

        a.remotes = existing.copy(allowOverrides = false)
        b.remotes = existing.copy(owner = emptyList())
        val revoked = a.send(b)
        val reset = b.send(a)
        a.receive(b, reset)
        b.receive(a, revoked)
        b.sync = b.newSync()
        b.receive(a, populated)
        assertEquals(RemoteBindings(), a.remotes)
        assertEquals(RemoteBindings(), b.remotes)
    }

    @Test
    fun overridesFollowLinkedProfilesWithoutSharingOwnerSettingsOrUnmatchedBindings() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") + OWNER_SEED.copy(id = other, name = "B") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        val custom = listOf(home.copy(action = RemoteAction.SEARCH))
        a.remotes = RemoteBindings(
            owner = listOf(home), allowOverrides = true,
            overrides = mapOf(baby.value to custom, other.value to listOf(home.copy(action = RemoteAction.POWER))),
        )
        val linked = mapOf(other.value to baby.value)
        val packet = a.sync.export(b.name, setOf(baby.value), false, setOf(baby.value))
        assertFalse(packet.contains(REMOTE_BUTTONS))
        assertFalse(packet.contains(ALLOW_REMOTE_OVERRIDES))
        assertFalse(packet.contains("POWER"))
        b.sync.receive(a.name, packet, linked, false, SyncPreference.REMOTE, setOf(other.value))
        assertEquals(RemoteBindings(overrides = mapOf(other.value to custom)), b.remotes)
        val reply = b.sync.export(a.name, linked.keys, false, setOf(other.value))
        a.sync.receive(b.name, reply, mapOf(baby.value to other.value), false, managedIds = setOf(baby.value))

        a.remotes = a.remotes.copy(overrides = a.remotes.overrides - baby.value)
        b.sync.receive(a.name, a.sync.export(b.name, setOf(baby.value), true), linked, false)
        assertEquals(RemoteBindings(), b.remotes)
        val personal = a.sync.export(b.name, setOf(owner), false, personalOnly = true)
        for (key in listOf(REMOTE_BUTTONS, ALLOW_REMOTE_OVERRIDES, REMOTE_OVERRIDES)) {
            assertFalse(personal.contains(key))
        }
    }

    @Test
    fun rejectsPrivateDeviceIdsAndInvalidAssignmentsFromPeers() {
        for (key in listOf(REMOTE_BUTTONS, REMOTE_OVERRIDES)) {
            assertThrows(IllegalArgumentException::class.java) {
                verifyField(key, Json.encodeToString(listOf(home.copy(key = home.key.copy(descriptor = "local")))))
            }
            assertThrows(IllegalArgumentException::class.java) {
                verifyField(key, Json.encodeToString(listOf(home.copy(action = RemoteAction.OPEN_APP))))
            }
        }
        assertThrows(IllegalArgumentException::class.java) { verifyField(ALLOW_REMOTE_OVERRIDES, "yes") }
    }

    @Test
    fun scopedSettingsPreserveDisplayAndUnmatchedPeople() = test { a, b ->
        val location = GeoLocation("Chicago", null, null, 41.88, -87.63)
        a.settings.setLocation(location)
        a.settings.setNoticeFamily(NoticeFamily.APPS, false)
        a.settings.setUnit(TemperatureUnit.CELSIUS)
        a.settings.setNavigationSounds(false)
        a.settings.setLowEffects(true)
        a.settings.setBuiltInPlexPlayer(true)
        a.settings.setUiScale(110)
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Local") }
        pair(a, b)
        val current = b.settings.settings.first()
        assertEquals(location, current.location)
        assertFalse(NoticeFamily.APPS in current.noticeFamilies)
        assertEquals(TemperatureUnit.CELSIUS, current.unit)
        assertFalse(current.navigationSounds)
        assertFalse(current.lowEffects)
        assertTrue(current.builtInPlexPlayer)
        assertTrue(a.settings.settings.first().builtInPlexPlayer)
        assertEquals(100, current.display.uiScale)
        assertEquals(listOf(owner, other.value), current.profiles.map { it.id.value })
        assertEquals("Local", current.profiles.last().name)
    }

    @Test
    fun houseSettingsRoundTripAndPerTvSettingsStay() = test { a, b ->
        a.settings.updateStatusBar { it.copy(enabled = true, opacity = 50) }
        a.settings.setPickerRule(PickerRule.EVERY_WAKE)
        a.settings.setBuiltInPlexPlayer(true)
        a.settings.setRecentPortraits(true)
        a.settings.updateStreaming { it.copy(client = StreamClient.OVERWATCH) }
        a.settings.setAreaLocked(SettingsArea.APPEARANCE, true)
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.settings.setCanChangeSettings(baby, true)
        a.updates.setAutoInstall(false)
        a.updates.setInterval(UpdateInterval.HOURS_3)
        a.updates.setChannel(UpdateChannel.BETA)
        a.settings.setLowEffects(true)
        a.settings.setScreenSize(90)
        val links = mapOf(owner to owner, other.value to baby.value)
        val payload = a.sync.export(b.name, setOf(owner, baby.value), true)
        val access = b.sync.receive(a.name, payload, links, true, SyncPreference.REMOTE).single()
        assertEquals(CAN_CHANGE_SETTINGS, access.key)
        assertTrue(access.weakensLock)
        assertTrue(b.settings.settings.first().locks.allowed.isEmpty())
        b.sync.receive(a.name, payload, links, true, choice = SyncChoice(access, keepHere = false))
        val got = b.settings.settings.first()
        assertEquals(a.settings.settings.first().statusBar, got.statusBar)
        assertEquals(PickerRule.EVERY_WAKE, got.pickerRule)
        assertTrue(got.builtInPlexPlayer && got.recentPortraits)
        assertEquals(StreamClient.OVERWATCH, got.streaming.client)
        assertTrue(SettingsArea.APPEARANCE in got.locks.locked)
        assertEquals(setOf(other), got.locks.allowed)
        val prefs = b.updates.prefs.first()
        assertFalse(prefs.autoInstall)
        assertEquals(UpdateInterval.HOURS_3, prefs.interval)
        assertEquals(UpdateChannel.STABLE, prefs.channel)
        assertFalse(got.lowEffects)
        assertEquals(100, got.display.screenSize)
    }

    @Test
    fun liveTvAccessFromAnotherTvWaitsForApproval() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.settings.setCanWatchLive(baby, true)
        val links = mapOf(owner to owner, other.value to baby.value)
        val payload = a.sync.export(b.name, setOf(owner, baby.value), true)
        val access = b.sync.receive(a.name, payload, links, true, SyncPreference.REMOTE).single()
        assertEquals(CAN_WATCH_LIVE, access.key)
        assertTrue(access.weakensLock)
        assertTrue(b.settings.settings.first().locks.liveViewers.isEmpty())
        b.sync.receive(a.name, payload, links, true, choice = SyncChoice(access, keepHere = false))
        assertEquals(setOf(other), b.settings.settings.first().locks.liveViewers)
    }

    @Test
    fun cameraAccessFromAnotherTvWaitsForApproval() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "A") }
        a.settings.setCanViewCameras(baby, true)
        val links = mapOf(owner to owner, other.value to baby.value)
        val payload = a.sync.export(b.name, setOf(owner, baby.value), true)
        val access = b.sync.receive(a.name, payload, links, true, SyncPreference.REMOTE).single()
        assertEquals(CAN_VIEW_CAMERAS, access.key)
        assertTrue(access.weakensLock)
        assertTrue(b.settings.settings.first().locks.cameraViewers.isEmpty())
        b.sync.receive(a.name, payload, links, true, choice = SyncChoice(access, keepHere = false))
        assertEquals(setOf(other), b.settings.settings.first().locks.cameraViewers)
        assertTrue(b.settings.settings.first().locks.allowed.isEmpty())
    }

    @Test
    fun settingsFromANewerBuildApplyWhatThisBuildKnows() = test { a, b ->
        pair(a, b)
        a.settings.updateStatusBar { it.copy(enabled = true, opacity = 50) }
        a.settings.setPickerRule(PickerRule.EVERY_WAKE)
        a.settings.updateStreaming { it.copy(client = StreamClient.OVERWATCH) }
        a.settings.setAreaLocked(SettingsArea.APPEARANCE, true)
        val packet = Json.decodeFromString<SyncPacket>(a.send(b))
        val shared = packet.groups.getValue(SHARED)
        fun newer(key: String, change: (String) -> String) = key to shared.getValue(key).let { it.copy(value = change(it.value!!)) }
        val fromNewer = shared + mapOf(
            newer(STATUS_BAR) {
                it.removeSuffix("}") + ",\"future\":1,\"systemOrder\":[\"CLOCK\",\"FUTURE\"]," +
                    "\"visibility\":{\"FUTURE\":\"ALWAYS\",\"CLOCK\":\"NEVER\",\"WEATHER\":\"SOMETIMES\"}}"
            },
            newer(STREAMING) { it.removeSuffix("}") + ",\"future\":true}" },
            newer(LOCKED_AREAS) { "$it,ZZ_FUTURE" },
            newer(PICKER_RULE) { "FUTURE_RULE" },
        )
        val payload = Json.encodeToString(SyncPacket(SCHEMA, packet.groups + (SHARED to fromNewer), packet.retired, false))
        assertTrue(b.receive(a, payload).isEmpty())
        val got = b.settings.settings.first()
        assertTrue(got.statusBar.enabled)
        assertEquals(50, got.statusBar.opacity)
        assertEquals(listOf(SystemItem.CLOCK), got.statusBar.systemOrder)
        assertEquals(mapOf(SystemItem.CLOCK to Visibility.NEVER), got.statusBar.visibility)
        assertEquals(StreamClient.OVERWATCH, got.streaming.client)
        assertTrue(SettingsArea.APPEARANCE in got.locks.locked)
        assertEquals(PickerRule.AFTER_30_MIN, got.pickerRule)
        val reply = Json.decodeFromString<SyncPacket>(b.send(a)).groups.getValue(SHARED)
        for (key in listOf(STATUS_BAR, STREAMING, LOCKED_AREAS)) {
            assertEquals(key, fromNewer.getValue(key).version, reply.getValue(key).version)
        }
    }

    @Test
    fun peopleWhoFirstMeetInsideALinkCombineListsAndAgreeOnTheRest() = test { a, b ->
        a.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000001"))
        b.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000002"))
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        pair(a, b)
        a.apps.prefs = listOf(AppPref(baby.value, "x", true, false, 0), AppPref(baby.value, "both", true, false, 1))
        b.apps.prefs = listOf(AppPref(other.value, "both", true, false, 0), AppPref(other.value, "y", true, false, 1))
        a.settings.updateYouTubeChannels(baby) { listOf("UC0000000000000000000001") }
        b.settings.updateYouTubeChannels(other) { listOf("UC0000000000000000000002") }
        a.settings.setSteamId(baby, "76561198000000001")
        b.settings.setSteamId(other, "76561198000000002")
        val linksA = mapOf(owner to owner, baby.value to other.value)
        val linksB = mapOf(owner to owner, other.value to baby.value)
        val left = a.sync.export(b.name, linksA.keys, true)
        val right = b.sync.export(a.name, linksB.keys, true)
        assertTrue(a.sync.receive(b.name, right, linksA, true, firstMeeting = mapOf(baby.value to SyncPreference.LOCAL)).isEmpty())
        assertTrue(b.sync.receive(a.name, left, linksB, true, firstMeeting = mapOf(other.value to SyncPreference.REMOTE)).isEmpty())
        b.sync.receive(a.name, a.sync.export(b.name, linksA.keys, true), linksB, true)
        a.sync.receive(b.name, b.sync.export(a.name, linksB.keys, true), linksA, true)
        for ((tv, id) in listOf(a to baby, b to other)) {
            val pinned = tv.apps.prefs.filter { it.profileId == id.value && it.pinned }.sortedBy { it.pinOrder }
            assertEquals(listOf("x", "both", "y"), pinned.map { it.packageName })
            val current = tv.settings.settings.first()
            assertEquals(listOf("UC0000000000000000000001", "UC0000000000000000000002"), current.youtubeChannels[id.value])
            assertEquals("76561198000000001", current.steamIds[id.value])
        }
    }

    @Test
    fun aPinSetOnBothCopiesWhenTheyFirstMeetWaitsForTheOwner() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley", pinHash = pin) }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley", pinHash = pin.replace("s+Xx", "h+Xx")) }
        pair(a, b)
        val links = mapOf(owner to owner, other.value to baby.value)
        val conflicts = b.sync.receive(
            a.name, a.sync.export(b.name, setOf(owner, baby.value), true), links, true,
            firstMeeting = mapOf(other.value to SyncPreference.REMOTE),
        )
        assertEquals(listOf("Ashley · PIN"), conflicts.map { it.label })
        assertEquals(pin.replace("s+Xx", "h+Xx"), b.settings.profiles.first().last().pinHash)
    }

    @Test
    fun upgradedPeerKeepsAConfiguredValueOverAnUntouchedDefault() = test { a, b ->
        pair(a, b)
        a.settings.setBuiltInPlexPlayer(true)
        a.receive(b, b.send(a))
        b.receive(a, a.send(b))
        assertTrue(b.settings.settings.first().builtInPlexPlayer)
        assertTrue(a.settings.settings.first().builtInPlexPlayer)
    }

    @Test
    fun untouchedNewSettingLosesToAConfiguredOneFromAnUpgradedPeer() = test { a, b ->
        a.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000001"))
        b.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000002"))
        a.settings.setBuiltInPlexPlayer(true)
        a.updates.setInterval(UpdateInterval.HOURS_3)
        val configured = a.send(b)
        val untouched = b.send(a)
        a.receive(b, untouched)
        b.receive(a, configured)
        assertTrue(a.settings.settings.first().builtInPlexPlayer)
        assertTrue(b.settings.settings.first().builtInPlexPlayer)
        assertEquals(UpdateInterval.HOURS_3, a.updates.prefs.first().interval)
        assertEquals(UpdateInterval.HOURS_3, b.updates.prefs.first().interval)
    }

    @Test
    fun untouchedEmptyPinOrderLosesToAConfiguredOne() = test { a, b ->
        a.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000001"))
        b.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000002"))
        a.apps.prefs = listOf(AppPref(owner, "y", true, false, 0), AppPref(owner, "x", true, false, 1))
        val configured = a.send(b)
        val untouched = b.send(a)
        a.receive(b, untouched)
        b.receive(a, configured)
        for (tv in listOf(a, b)) {
            val pinned = tv.apps.prefs.filter { it.pinned }.sortedBy { it.pinOrder }
            assertEquals(listOf("y", "x"), pinned.map { it.packageName })
        }
    }

    @Test
    fun editsMergeAfterProcessRestartWithoutEchoOrReplay() = test { a, b ->
        pair(a, b)
        val old = b.send(a)
        a.settings.updateProfiles { it.map { p -> p.copy(accent = AccentColor.GREEN) } }
        b.settings.setUiSounds(false)
        a.sync = a.newSync()
        b.sync = b.newSync()
        val left = a.send(b)
        val right = b.send(a)
        a.receive(b, right)
        b.receive(a, left)
        val converged = a.send(b)
        a.receive(b, old)
        a.receive(b, b.send(a))
        assertEquals(converged, a.send(b))
        for (tv in listOf(a, b)) {
            assertFalse(tv.settings.settings.first().uiSounds)
            assertEquals(AccentColor.GREEN, tv.settings.profiles.first().single().accent)
        }
    }

    @Test
    fun mergesPinMembershipAndHidingWinsWhileNormalizingOrder() = test { a, b ->
        pair(a, b)
        a.apps.prefs = listOf(AppPref(owner, "a", true, false, 0), AppPref(owner, "both", true, false, 1))
        b.apps.prefs = listOf(AppPref(owner, "b", true, false, 0), AppPref(owner, "both", false, true, 0))
        val left = a.send(b)
        val right = b.send(a)
        a.receive(b, right)
        b.receive(a, left)
        assertEquals(a.apps.prefs, b.apps.prefs)
        val pinned = a.apps.prefs.filter { it.pinned }
        assertEquals(setOf("a", "b"), pinned.map { it.packageName }.toSet())
        assertEquals(listOf(0, 1), pinned.map { it.pinOrder })
        assertEquals("both", b.apps.prefs.single { it.hidden && !it.pinned }.packageName)
        a.apps.prefs = emptyList()
        b.receive(a, a.send(b))
        assertTrue(b.apps.prefs.isEmpty())
    }

    @Test
    fun anEmptySetupTvNeverClearsAnExistingPinOrConfiguredAccount() = test { a, b ->
        b.updatePin(pin)
        b.signIn("configured-token")
        val empty = a.send(b)
        val configured = b.send(a)
        assertTrue(a.receive(b, configured, SyncPreference.LOCAL).isEmpty())
        assertTrue(b.receive(a, empty, SyncPreference.REMOTE).isEmpty())
        for (tv in listOf(a, b)) {
            assertEquals(pin, tv.settings.profiles.first().single().pinHash)
            assertEquals("configured-token", tv.secrets.youtubeAccounts.first()[owner]?.refreshToken)
        }
    }

    @Test
    fun simultaneousPinEditsWaitForOwnerAndDoNotLeakIntoTheJournal() = test { a, b ->
        pair(a, b)
        a.updatePin(pin)
        val replacement = pin.replace("s+Xx", "h+Xx")
        b.updatePin(replacement)
        val left = a.send(b)
        val right = b.send(a)
        val review = b.receive(a, left).single()
        assertEquals("Owner · PIN", review.label)
        assertEquals("Owner · PIN", a.receive(b, right).single().label)
        assertEquals(replacement, b.settings.profiles.first().single().pinHash)
        assertEquals(pin, a.settings.profiles.first().single().pinHash)
        assertEquals(pin, b.sync.inspectProfiles(left).single().pinHash)
        b.receive(a, left, choice = SyncChoice(review, keepHere = false))
        a.receive(b, b.send(a))
        b.receive(a, right)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        assertFalse(b.journal!!.contains(pin))
        a.updatePin(null)
        val clear = a.send(b)
        val removal = b.receive(a, clear, SyncPreference.REMOTE).single()
        assertEquals("Owner · PIN", removal.label)
        assertTrue(removal.weakensLock)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        b.receive(a, clear, choice = SyncChoice(removal, keepHere = false))
        assertNull(b.settings.profiles.first().single().pinHash)
    }

    @Test
    fun setupMergesConfiguredSettingsButEachPinAndSignInNeedsItsOwnDecision() = test { a, b ->
        val otherPin = pin.replace("s+Xx", "h+Xx")
        a.updatePin(pin)
        b.updatePin(otherPin)
        a.signIn("left-token")
        b.signIn("right-token")
        a.settings.setBuiltInPlexPlayer(true)
        b.settings.setUiSounds(false)
        val left = a.send(b)
        val right = b.send(a)
        val here = a.receive(b, right, SyncPreference.LOCAL)
        val there = b.receive(a, left, SyncPreference.REMOTE)
        for (reviews in listOf(here, there)) {
            assertEquals(setOf(PIN, YOUTUBE), reviews.map { it.key }.toSet())
            for (review in reviews) {
                assertFalse(review.toString().contains("token"))
                assertFalse(review.here.contains("token") || review.there.contains("token"))
                assertFalse(review.here.contains(pin) || review.there.contains(otherPin))
            }
        }
        assertEquals("left-token", a.secrets.youtubeAccounts.first()[owner]?.refreshToken)
        assertEquals("right-token", b.secrets.youtubeAccounts.first()[owner]?.refreshToken)
        assertEquals(otherPin, b.settings.profiles.first().single().pinHash)
        assertFalse(a.settings.settings.first().uiSounds)
        assertTrue(b.settings.settings.first().builtInPlexPlayer)

        val keepPin = SyncChoice(there.single { it.key == PIN }, keepHere = true)
        val remaining = b.receive(a, left, choice = keepPin).single()
        assertEquals(YOUTUBE, remaining.key)
        assertEquals(YOUTUBE, a.receive(b, b.send(a)).single().key)
        assertEquals(otherPin, a.settings.profiles.first().single().pinHash)
        assertTrue(b.receive(a, a.send(b), choice = SyncChoice(remaining, keepHere = false)).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        val stable = b.send(a)
        repeat(3) {
            assertTrue(b.receive(a, a.send(b)).isEmpty())
            assertTrue(a.receive(b, b.send(a)).isEmpty())
        }
        assertEquals(stable, b.send(a))
        assertEquals("left-token", b.secrets.youtubeAccounts.first()[owner]?.refreshToken)
        assertFalse(b.send(Tv("third")).contains("left-token"))
        assertFalse(b.journal!!.contains("left-token") || b.journal!!.contains(otherPin))
    }

    @Test
    fun identicalPinChoicesAreScopedToTheReviewedProfileAndBothVersions() = test { a, b ->
        val otherPin = pin.replace("s+Xx", "h+Xx")
        val replacement = pin.replace("s+Xx", "m+Xx")
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        a.updatePin(pin)
        b.updatePin(otherPin)
        val links = mapOf(owner to owner, other.value to baby.value)
        suspend fun exchange(choice: SyncChoice? = null) = b.sync.receive(
            a.name, a.sync.export(b.name, links.values.toSet(), true), links, true, choice = choice,
        )
        val reviews = exchange()
        assertEquals(setOf(owner, other.value), reviews.map { it.group }.toSet())
        val useOwnerPin = SyncChoice(reviews.single { it.group == owner }, keepHere = false)
        assertEquals(other.value, exchange(useOwnerPin).single().group)
        assertEquals(listOf(pin, otherPin), b.settings.profiles.first().map { it.pinHash })
        val useChildPin = SyncChoice(exchange().single(), keepHere = false)
        a.sync.rehashPin(baby, pin, replacement)
        val updated = exchange(useChildPin).single()
        assertNotEquals(useChildPin.conflict.revision, updated.revision)
        assertEquals(otherPin, b.settings.profiles.first().last().pinHash)
        b.sync.rehashPin(other, otherPin, pin)
        assertEquals(other.value, exchange(SyncChoice(updated, keepHere = false)).single().group)
        assertEquals(pin, b.settings.profiles.first().last().pinHash)
    }

    @Test
    fun swappedOfflineNamesResolveTogetherAndDoNotBlockOtherFields() = test { a, b ->
        val linksA = mapOf(owner to owner, baby.value to other.value)
        val linksB = mapOf(owner to owner, other.value to baby.value)
        suspend fun send() = a.sync.export(b.name, linksA.keys, true)
        suspend fun reply() = b.sync.export(a.name, linksB.keys, true)
        suspend fun receive(packet: String, choice: SyncChoice? = null) =
            b.sync.receive(a.name, packet, linksB, true, choice = choice)

        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Bob") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Bob") }
        assertTrue(receive(send()).isEmpty())
        assertTrue(a.sync.receive(b.name, reply(), linksA, true).isEmpty())
        a.settings.updateProfiles {
            listOf(it.first().copy(name = "Carol", accent = AccentColor.GREEN), it.last().copy(name = "Dan"))
        }
        b.settings.updateProfiles {
            listOf(it.first().copy(name = "Dan", accent = AccentColor.ORANGE), it.last().copy(name = "Carol"))
        }
        a.settings.setUiSounds(false)
        val packet = send()
        val reviews = receive(packet)
        val names = reviews.single { it.key == NAME }
        assertEquals("Dan, Carol", names.here)
        assertEquals("Carol, Dan", names.there)
        assertFalse(names.nameTaken)
        assertFalse(b.settings.settings.first().uiSounds)
        val accent = reviews.single { it.key == ACCENT }
        assertEquals(names, receive(packet, SyncChoice(accent, keepHere = false)).single())
        assertEquals(AccentColor.GREEN, b.settings.profiles.first().first().accent)

        a.settings.updateProfiles { listOf(it.first(), it.last().copy(name = "Eve")) }
        send()
        a.settings.updateProfiles { listOf(it.first(), it.last().copy(name = "Dan")) }
        val newer = send()
        val refreshed = receive(newer, SyncChoice(names, keepHere = false)).single()
        assertNotEquals(names.revision, refreshed.revision)
        assertEquals(listOf("Dan", "Carol"), b.settings.profiles.first().map { it.name })
        assertTrue(receive(newer, SyncChoice(refreshed, keepHere = false)).isEmpty())
        assertTrue(a.sync.receive(b.name, reply(), linksA, true).isEmpty())
        assertTrue(receive(packet).isEmpty())
        for (tv in listOf(a, b)) assertEquals(listOf("Carol", "Dan"), tv.settings.profiles.first().map { it.name })
    }

    @Test
    fun nameTakenByAnUnlinkedProfileAllowsKeepingHereWithoutBlockingOtherChanges() = test { a, b ->
        pair(a, b)
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Carol") }
        a.settings.updateProfiles { listOf(it.single().copy(name = "CAROL")) }
        a.settings.setNavigationSounds(false)
        val packet = a.send(b)
        val review = b.receive(a, packet).single()
        assertTrue(review.nameTaken)
        assertFalse(b.settings.settings.first().navigationSounds)
        assertEquals(review, b.receive(a, packet, choice = SyncChoice(review, keepHere = false)).single())
        assertTrue(b.receive(a, packet, choice = SyncChoice(review, keepHere = true)).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertEquals(OWNER_SEED.name, a.settings.profiles.first().single().name)
        assertEquals(listOf(OWNER_SEED.name, "Carol"), b.settings.profiles.first().map { it.name })
    }

    @Test
    fun offlineEditsSurviveRePairAndSetupPriorityCannotOverrideSharedHistory() = test { a, b ->
        pair(a, b)
        val old = b.send(a)
        a.sync.forget(b.name)
        b.sync.forget(a.name)
        a.sync = a.newSync()
        b.sync = b.newSync()
        a.settings.updateProfiles { it.map { p -> p.copy(accent = AccentColor.GREEN) } }
        b.settings.updateProfiles { it.map { p -> p.copy(accent = AccentColor.ORANGE) } }
        a.settings.setUiSounds(false)
        b.settings.setBuiltInPlexPlayer(true)
        val left = a.send(b)
        val right = b.send(a)
        val review = a.receive(b, right, SyncPreference.REMOTE).single()
        assertEquals(ACCENT, review.key)
        assertEquals(ACCENT, b.receive(a, left, SyncPreference.LOCAL).single().key)
        assertEquals(AccentColor.GREEN, a.settings.profiles.first().single().accent)
        assertEquals(AccentColor.ORANGE, b.settings.profiles.first().single().accent)
        assertTrue(a.settings.settings.first().builtInPlexPlayer)
        assertFalse(b.settings.settings.first().uiSounds)
        assertTrue(a.receive(b, right, choice = SyncChoice(review, keepHere = true)).isEmpty())
        assertTrue(b.receive(a, a.send(b)).isEmpty())
        assertTrue(a.receive(b, old).isEmpty())
        assertEquals(AccentColor.GREEN, b.settings.profiles.first().single().accent)
        assertEquals(a.settings.settings.first(), b.settings.settings.first())
    }

    @Test
    fun sameChangesAndOneSidedPinUpdatesConvergeAcrossRestarts() = test { a, b ->
        pair(a, b)
        a.updatePin(pin)
        b.updatePin(pin)
        val left = a.send(b)
        val right = b.send(a)
        assertTrue(a.receive(b, right).isEmpty())
        assertTrue(b.receive(a, left).isEmpty())
        a.sync = a.newSync()
        b.sync = b.newSync()
        val updated = pin.replace("s+Xx", "h+Xx")
        a.updatePin(updated)
        assertTrue(b.receive(a, a.send(b)).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertTrue(b.receive(a, left).isEmpty())
        assertEquals(updated, b.settings.profiles.first().single().pinHash)
    }

    @Test
    fun acceptingAWeakerLockRequiresReviewEvenWhenTheOtherTvIsAhead() = test { a, b ->
        pair(a, b)
        a.settings.setAreaLocked(SettingsArea.BACKUP, false)
        val removal = a.send(b)
        val review = b.receive(a, removal, SyncPreference.REMOTE).single()
        assertEquals(LOCKED_AREAS, review.key)
        assertTrue(review.weakensLock)
        assertTrue(SettingsArea.BACKUP in b.settings.settings.first().locks.locked)
        assertTrue(b.receive(a, removal, choice = SyncChoice(review, keepHere = true)).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertTrue(SettingsArea.BACKUP in a.settings.settings.first().locks.locked)
    }

    @Test
    fun disconnectDuringProviderCheckCancelsReviewedPinRemoval() = test { a, b ->
        a.updatePin(pin)
        pair(a, b)
        a.updatePin(null)
        val review = b.receive(a, a.send(b)).single()
        assertTrue(review.weakensLock)
        val choice = SyncChoice(review, keepHere = false)
        val link = Agreement("pair", Plan(links = mapOf(owner to owner)))
        val ui = PairingUi(
            links = mapOf(a.name to link), reviews = mapOf(a.name to listOf(review)),
            pending = mapOf(a.name to choice), live = setOf(a.name),
        )
        val connection = Any()
        var current: Any? = connection
        val validating = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        b.sync = b.newSync(object : GoogleAuthApi by FakeGoogle {
            override suspend fun refresh(client: GoogleOAuthClient, refreshToken: String): TokenRefresh {
                validating.complete(Unit)
                resume.await()
                return FakeGoogle.refresh(client, refreshToken)
            }
        })
        a.signIn("new-token")
        val packet = a.send(b)
        val journal = b.journal
        val failure = withTimeout(10_000) {
            val attempt = async {
                runCatching {
                    b.sync.receive(a.name, packet, link.plan.links, true, choice = choice) {
                        ui.requireCurrent(a.name, link.route, choice, true, connection, current)
                    }
                }.exceptionOrNull()
            }
            validating.await()
            current = null
            resume.complete(Unit)
            attempt.await()
        }
        assertTrue(failure is ExpiredSync)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        assertTrue(b.secrets.youtubeAccounts.first().isEmpty())
        assertEquals(journal, b.journal)
        assertEquals(review, b.receive(a, packet).single())
    }

    @Test
    fun failedProviderCheckCanBeRetriedWithoutApplyingAnUnrelatedChoice() = test { a, b ->
        a.signIn("retry-token")
        b.sync = b.newSync(google = null)
        val packet = a.send(b)
        val retry = b.receive(a, packet).single()
        assertTrue(retry.retryOnly)
        assertTrue(b.secrets.youtubeAccounts.first().isEmpty())
        b.sync = b.newSync()
        assertTrue(b.receive(a, packet, choice = SyncChoice(retry, keepHere = false)).isEmpty())
        assertEquals("retry-token", b.secrets.youtubeAccounts.first()[owner]?.refreshToken)
    }

    @Test
    fun rehashDoesNotInvalidateAnOfflinePinChange() = test { a, b ->
        a.updatePin(pin)
        pair(a, b)
        val replacement = pin.replace("s+Xx", "h+Xx")
        val rehashed = pin.replace("s+Xx", "m+Xx")
        val previous = Json.decodeFromString<SyncPacket>(a.send(b)).groups.getValue(owner).getValue(PIN)
        a.sync.rehashPin(OWNER_SEED.id, pin, rehashed)
        val updated = Json.decodeFromString<SyncPacket>(a.send(b)).groups.getValue(owner).getValue(PIN)
        assertEquals(previous.version, updated.version)
        assertEquals(rehashed, updated.value)
        b.updatePin(replacement)
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        a.sync.rehashPin(OWNER_SEED.id, pin, rehashed)
        assertEquals(replacement, a.settings.profiles.first().single().pinHash)
    }

    @Test
    fun localResolutionOfRemovalPropagatesAndBlocksReplay() = test { a, b ->
        a.updatePin(pin)
        pair(a, b)
        a.updatePin(null)
        val clear = a.send(b)
        val review = b.receive(a, clear).single()
        assertTrue(b.receive(a, clear, choice = SyncChoice(review, keepHere = true)).isEmpty())
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertTrue(b.receive(a, clear).isEmpty())
        assertEquals(pin, a.settings.profiles.first().single().pinHash)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
    }

    @Test
    fun rejectsInvalidVerifierAndDoesNotPublishCorruptLocalSettings() = test { a, b ->
        a.updatePin(pin)
        pair(a, b)
        val bad = a.send(b).replace(pin, "bad")
        assertTrue(runCatching { b.receive(a, bad, SyncPreference.REMOTE) }.isFailure)
        assertTrue(runCatching { b.sync.inspectProfiles(bad) }.isFailure)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        a.prefs.edit { it[SettingsKeys.PROFILES_JSON] = "broken" }
        assertTrue(runCatching { a.send(b) }.isFailure)
    }

    @Test
    fun managedDirectoryIncludesOnlyIdentityAndOnlyTargetsLinkedPeople() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "A", pinHash = pin) }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "B") }
        a.apps.prefs = listOf(AppPref(baby.value, "private", true, false, 0))
        a.signIn("grant-owner")
        val packet = a.sync.export(b.name, setOf(baby.value), false, setOf(baby.value))
        assertFalse(packet.contains("grant-owner"))
        assertFalse(packet.contains("private"))
        val linked = mapOf(other.value to baby.value)
        b.sync.receive(a.name, packet, linked, false, SyncPreference.REMOTE, setOf(other.value))
        val people = b.settings.profiles.first()
        assertEquals(OWNER_SEED, people.first())
        assertEquals(other, people.last().id)
        assertEquals(pin, people.last().pinHash)
        assertTrue(runCatching { b.sync.receive(a.name, packet, mapOf(owner to baby.value), false) }.isFailure)
        val managed = a.sync.export(b.name, setOf(owner), false, personalOnly = true)
        assertTrue(a.sync.inspectProfiles(managed).isEmpty())
        assertTrue(runCatching { b.receive(a, managed) }.isFailure)
    }

    private val her = "00000000-0000-0000-0000-00000000000f"

    private fun personalPacket(order: List<String>): String {
        val version = Version(her, mapOf(her to 5L))
        val fields = order.associate { APP + it to Field(PINNED, version) } +
            (ORDER to Field(Json.encodeToString(order), version))
        return Json.encodeToString(SyncPacket(SCHEMA, mapOf(owner to fields), emptySet(), true))
    }

    private fun youtube(token: String) = Json.encodeToString(
        YouTubeGrant(GoogleOAuthClient("test", "test-secret"), YouTubeAccount(token, "Ashley"), emptyList()),
    )

    @Test
    fun changeOnOneTvWhileThePersonIsAwayArrivesLater() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        a.sync.holdPersonal(baby.value, personalPacket(listOf("org.example.app")))
        val data = a.sync.export(b.name, setOf(owner, baby.value), true, setOf(baby.value))
        b.sync.receive(a.name, data, mapOf(owner to owner, other.value to baby.value), true)
        val pinned = b.apps.prefs.filter { it.profileId == other.value && it.pinned }.map { it.packageName }
        assertEquals(listOf("org.example.app"), pinned)
        assertTrue(a.apps.prefs.none { it.profileId == baby.value })
    }

    @Test
    fun separateHereOrdinaryThereMergesThroughHeld() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        b.apps.prefs = listOf(AppPref(other.value, "org.example.app", true, false, 0))
        val data = b.sync.export(a.name, setOf(owner, other.value), true)
        a.sync.receive(b.name, data, mapOf(owner to owner, baby.value to other.value), true, managedIds = setOf(baby.value))
        assertTrue(a.apps.prefs.none { it.profileId == baby.value })
        val empty = Json.encodeToString(SyncPacket(SCHEMA, mapOf(owner to emptyMap()), emptySet(), true))
        val reply = Json.decodeFromString<SyncPacket>(a.sync.holdPersonal(baby.value, empty))
        assertTrue(reply.personalOnly)
        val fields = reply.groups.getValue(owner)
        assertEquals(PINNED, fields.getValue(APP + "org.example.app").value)
        assertEquals(listOf("org.example.app"), Json.decodeFromString<List<String>>(fields.getValue(ORDER).value!!))
        assertTrue(a.apps.prefs.none { it.profileId == baby.value })

        val own = Tv("ashley")
        own.journal = Json.encodeToString(Journal("00000000-0000-0000-0000-000000000000"))
        own.sync.receive(MAIN_USER, Json.encodeToString(reply), mapOf(owner to owner), false, personalOnly = true)
        assertEquals(listOf("org.example.app"), own.apps.prefs.filter { it.pinned }.map { it.packageName })
    }

    @Test
    fun heldGrantFromOnePeerIsNotForwardedToAnother() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        b.secrets.setYouTubeClient(GoogleOAuthClient("test", "test-secret"))
        b.secrets.updateYouTubeAccounts { mapOf(other.value to YouTubeAccount("grant-ashley", "Ashley")) }
        val data = b.sync.export(a.name, setOf(owner, other.value), true)
        assertTrue(data.contains("grant-ashley"))
        a.sync.receive(b.name, data, mapOf(owner to owner, baby.value to other.value), true, managedIds = setOf(baby.value))
        assertTrue(a.secrets.youtubeAccounts.first().isEmpty())
        val third = a.sync.export("third", setOf(owner, baby.value), true, setOf(baby.value))
        assertFalse(third.contains("grant-ashley"))
        val back = a.sync.export(b.name, setOf(owner, baby.value), true, setOf(baby.value))
        assertTrue(back.contains("grant-ashley"))
        assertTrue(a.sync.holdPersonal(baby.value, personalPacket(emptyList())).contains("grant-ashley"))
    }

    @Test
    fun managedUserReturningWithAnotherSignInGetsTheSameScopedReview() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        b.settings.updateProfiles { it + OWNER_SEED.copy(id = other, name = "Ashley") }
        b.secrets.setYouTubeClient(GoogleOAuthClient("test", "test-secret"))
        b.secrets.updateYouTubeAccounts { mapOf(other.value to YouTubeAccount("peer-token", "Ashley")) }
        val snapshot = b.sync.export(a.name, setOf(other.value), false)
        suspend fun receive(choice: SyncChoice? = null) = a.sync.receive(
            b.name, snapshot, mapOf(baby.value to other.value), false, SyncPreference.REMOTE,
            managedIds = setOf(baby.value), choice = choice,
        )
        assertTrue(receive().isEmpty())
        val personal = mapOf(YOUTUBE to Field(youtube("own-token"), Version.first(her)))
        val packet = Json.encodeToString(SyncPacket(SCHEMA, mapOf(owner to personal), emptySet(), true))
        val held = a.sync.holdPersonal(baby.value, packet)
        assertTrue(held.contains("own-token"))
        assertFalse(held.contains("peer-token"))
        val review = receive().single()
        assertEquals(baby.value, review.group)
        assertEquals(YOUTUBE, review.key)
        assertTrue(receive(SyncChoice(review, keepHere = false)).isEmpty())
        assertTrue(a.sync.holdPersonal(baby.value, packet).contains("peer-token"))
        assertFalse(a.sync.export("third", setOf(baby.value), false, setOf(baby.value)).contains("peer-token"))
        assertTrue(a.secrets.youtubeAccounts.first().isEmpty())
    }

    @Test
    fun ownGrantHeldFromTheirCopyIsSharedWithEveryPeer() = test { a, _ ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        val fields = mapOf(YOUTUBE to Field(youtube("grant-own"), Version(her, mapOf(her to 1L))))
        a.sync.holdPersonal(baby.value, Json.encodeToString(SyncPacket(SCHEMA, mapOf(owner to fields), emptySet(), true)))
        assertTrue(a.sync.export("third", setOf(owner, baby.value), true, setOf(baby.value)).contains("grant-own"))
        assertTrue(a.secrets.youtubeAccounts.first().isEmpty())
    }

    @Test
    fun heldCopyIsDroppedOnceThePersonIsNoLongerSeparate() = test { a, b ->
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Ashley") }
        a.sync.holdPersonal(baby.value, personalPacket(listOf("org.example.app")))
        assertTrue(a.sync.export(b.name, setOf(owner, baby.value), true, setOf(baby.value)).contains("org.example.app"))
        a.sync.export(b.name, setOf(owner, baby.value), true)
        assertTrue(a.held.fields(baby.value).isEmpty())
    }

    @Test
    fun separateUserFollowsMainSettingsWithoutPairingAndKeepsPersonalData() = test { a, b ->
        a.signIn("grant-owner")
        a.secrets.setGridApiKey(GridKey("house-grid"))
        a.updatePin(pin)
        a.settings.setTvSyncEnabled(false)
        a.settings.updateProfiles { it + OWNER_SEED.copy(id = baby, name = "Private name") }
        a.settings.setCanChangeSettings(baby, true)
        a.settings.setCanViewCameras(baby, true)
        a.settings.setSteamId(OWNER_SEED.id, "76561198000000001")
        a.settings.setInterfaceStyle(InterfaceStyle.NEXT)
        a.settings.setColorMode(ColorMode.SUN)
        a.settings.setFeaturedRow(true)
        a.settings.setAutoUiScale(false)
        a.settings.setAutoScreenSize(false)
        a.settings.setUiScale(110)
        a.settings.setScreenSize(90)
        a.settings.setLowEffects(true)
        a.settings.setLocation(GeoLocation("London", null, "GB", 51.5, -0.1))
        a.settings.setUnit(TemperatureUnit.CELSIUS)
        a.settings.setAppsOrder(AppOrder.MOST_USED)
        a.settings.setBuiltInPlexPlayer(true)
        a.settings.setLiveTuner(false)
        a.settings.setLiveChangeOnRest(true)
        a.settings.setRecentPortraits(true)
        a.settings.setShowToasts(false)
        a.settings.setNoticeFamily(NoticeFamily.APPS, false)
        a.settings.setNavigationSounds(false)
        a.settings.setUiSounds(false)
        a.settings.setPickerRule(PickerRule.EVERY_WAKE)
        a.settings.setAreaLocked(SettingsArea.DISPLAY, true)
        a.settings.updateStatusBar { it.copy(enabled = true, opacity = 50) }
        a.settings.updateStreaming { it.copy(client = StreamClient.OVERWATCH) }
        a.settings.updateGameHost { GameHostConfig("main-pc", uniqueId = "host-id") }
        a.updates.setChannel(UpdateChannel.BETA)
        a.updates.setAutoInstall(false)
        a.updates.setInterval(UpdateInterval.HOURS_3)
        b.settings.setSteamId(OWNER_SEED.id, "76561198000000002")
        b.settings.updateProfiles { listOf(OWNER_SEED.copy(name = "Local")) }
        val personal = b.settings.settings.first()
        val reply = a.mainReply()
        for (privateValue in listOf("grant-owner", "house-grid", pin, "Private name", baby.value, "76561198000000001", "host-id")) {
            assertFalse(privateValue in reply)
        }
        val received = Json.decodeFromString<ManagedView>(reply)
        assertFalse(received.enabled)
        b.settings.followMainUser(requireNotNull(received.settings))
        b.updates.followMainUser(requireNotNull(received.updates))
        assertEquals(a.settings.settingsForUsers.first(), b.settings.settingsForUsers.first())
        assertFalse(b.settings.settings.first().liveTuner)
        assertTrue(b.settings.settings.first().liveChangeOnRest)
        assertEquals(a.updates.prefs.first(), b.updates.prefs.first())
        val after = b.settings.settings.first()
        assertEquals(personal.profiles, after.profiles)
        assertEquals(personal.steamIds, after.steamIds)
        assertTrue(after.locks.allowed.isEmpty() && after.locks.cameraViewers.isEmpty())
        assertNull(b.secrets.gridApiKey.first())
        assertNull(a.journal)
        assertNull(b.journal)

        val defaults = Tv("reset").settings.settingsForUsers.first()
        b.settings.followMainUser(defaults)
        assertEquals(defaults, b.settings.settingsForUsers.first())
        assertEquals(personal, b.settings.settings.first())
    }

    @Test
    fun deferredHouseLeavesLocalSettingsAndLearnedPcDetailsIntact() = test { a, b ->
        val pc = GameHostConfig("gaming-pc", name = "Local PC", uniqueId = "local-id")
        b.settings.updateGameHost { pc }
        b.settings.setShowToasts(false)
        a.settings.updateGameHost { GameHostConfig(pc.address) }
        a.settings.setInterfaceStyle(InterfaceStyle.NEXT)
        val main = a.settings.settingsForUsers.first()
        b.settings.followMainUser(main.copy(house = null))
        assertFalse(b.settings.settings.first().showToasts)
        assertEquals(InterfaceStyle.NEXT, b.settings.settings.first().display.interfaceStyle)
        b.settings.followMainUser(main)
        assertTrue(b.settings.settings.first().showToasts)
        assertEquals(pc, b.settings.settings.first().gameHost)
    }

    @Test
    fun grantsTransferToDirectPeerOnlyAndLocalRemovalIsSticky() = test { a, b ->
        a.signIn("grant-one")
        a.secrets.setGridApiKey(GridKey("test-grid"))
        pair(a, b)
        assertEquals("grant-one", b.secrets.youtubeAccounts.first()[owner]?.refreshToken)
        assertEquals("test-grid", b.secrets.gridApiKey.first()?.value)
        b.settings.setYouTubeAccountChannels(OWNER_SEED.id, listOf("UC0000000000000000000001"))
        val onward = b.send(Tv("third"))
        assertFalse(onward.contains("grant-one"))
        assertFalse(onward.contains("test-grid"))
        assertFalse(b.journal!!.contains("grant-one"))
        assertNull(b.sync.signOutYouTube(owner, false))
        b.sync = b.newSync()
        b.receive(a, a.send(b), SyncPreference.REMOTE)
        assertTrue(b.secrets.youtubeAccounts.first().isEmpty())
        assertEquals("grant-one", a.secrets.youtubeAccounts.first()[owner]?.refreshToken)
    }

    @Test
    fun sharedKeyRemovalSurvivesOfflineReplayAndDoesNotRemoveAReplacement() = test { a, b ->
        a.secrets.setGridApiKey(GridKey("old-grid"))
        pair(a, b)
        val old = b.send(a)
        val access = a.secrets.secretsForSync().sharedAccess().single()
        a.sync.removeEverywhere(access)
        assertNull(a.secrets.gridApiKey.first())
        a.receive(b, old)
        assertNull(a.secrets.gridApiKey.first())
        b.receive(a, a.send(b))
        assertNull(b.secrets.gridApiKey.first())
        a.secrets.setGridApiKey(GridKey("new-grid"))
        assertTrue(runCatching { a.sync.removeEverywhere(access) }.isFailure)
        b.receive(a, a.send(b))
        assertEquals("new-grid", b.secrets.gridApiKey.first()?.value)
    }

    @Test
    fun globalRemovalBeatsReplayedSnapshotAndAllowsNewLocalGrant() = test { a, b ->
        a.signIn("grant-one")
        pair(a, b)
        val old = a.send(b)
        assertEquals("grant-one", a.sync.signOutYouTube(owner, true))
        b.receive(a, a.send(b))
        b.receive(a, old, SyncPreference.REMOTE)
        assertTrue(b.secrets.youtubeAccounts.first().isEmpty())
        b.signIn("grant-two")
        assertTrue(b.send(a).contains("grant-two"))
        assertFalse(b.send(a).contains("grant-one"))
        assertTrue(a.receive(b, b.send(a)).isEmpty())
        assertEquals("grant-two", a.secrets.youtubeAccounts.first()[owner]?.refreshToken)
    }

    @Test
    fun derivesPlexServerAndLinkedUserTokensFromProviderAndScopesDefaults() = test { a, b ->
        a.settings.setPlexServer(PlexServerConfig("server", "Name", listOf("http://unverified"), null))
        a.secrets.setPlex(PlexSecrets("account", "cached-owner"))
        a.settings.updateProfiles { it.map { p -> p.copy(plexUser = PlexUserLink(42, "child", "Child", false)) } }
        a.secrets.updatePlexProfileTokens { mapOf(owner to PlexProfileTokens("child", "user-token", "cached-user")) }
        a.defaults.defaults = listOf(PlayDefaultEntity(owner, "plex:123", "RESUME"))
        val packet = a.send(b)
        assertFalse(packet.contains("cached-owner"))
        assertFalse(packet.contains("cached-user"))
        assertFalse(packet.contains("unverified"))
        b.receive(a, packet, SyncPreference.REMOTE)
        assertEquals("derived-account", b.secrets.plex.first()?.serverToken)
        assertEquals("derived-user-token", b.secrets.plexProfileTokens.first()[owner]?.serverToken)
        assertEquals(a.defaults.defaults, b.defaults.defaults)
        assertNotEquals(a.settings.settings.first().plexServer, b.settings.settings.first().plexServer)
    }

    private object FakePlex : PlexTvApi {
        override suspend fun createPin(): PlexPin = error("unused")
        override suspend fun pollPin(id: Long): PlexPin = error("unused")
        override suspend fun homeUsers(accountToken: String) =
            listOf(PlexHomeUser(42, "child", "Child"))
        override suspend fun switchUser(accountToken: String, uuid: String, pin: String?): String = error("unused")
        override suspend fun resources(accountToken: String) = listOf(
            PlexResource("Test", "server", true, "derived-$accountToken", "server", listOf(
                PlexConnection(address = "192.168.1.10", local = true),
            )),
        )
    }

    private object FakeGoogle : GoogleAuthApi {
        override suspend fun requestCode(client: GoogleOAuthClient): DeviceCode = error("unused")
        override suspend fun poll(client: GoogleOAuthClient, deviceCode: String): DevicePoll = error("unused")
        override suspend fun refresh(client: GoogleOAuthClient, refreshToken: String) =
            TokenRefresh.Ok(AccessGrant("short-lived", 3600, null))
        override suspend fun revoke(token: String) = error("unused")
    }
}
