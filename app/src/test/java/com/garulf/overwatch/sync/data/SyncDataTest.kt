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
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.games.ArtworkSlot
import com.garulf.overwatch.games.ArtworkStore
import com.garulf.overwatch.games.GridKey
import com.garulf.overwatch.games.GridKind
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
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.Visibility
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.sync.BINDER_LIMIT
import com.garulf.overwatch.sync.HeldPeople
import com.garulf.overwatch.sync.Kind
import com.garulf.overwatch.sync.MAIN_USER
import com.garulf.overwatch.sync.ManagedPoll
import com.garulf.overwatch.sync.ManagedView
import com.garulf.overwatch.sync.Routed
import com.garulf.overwatch.sync.fitted
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdateStore
import com.garulf.overwatch.youtube.oauth.AccessGrant
import com.garulf.overwatch.youtube.oauth.DeviceCode
import com.garulf.overwatch.youtube.oauth.DevicePoll
import com.garulf.overwatch.youtube.oauth.GoogleAuthApi
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.TokenRefresh
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

        fun newSync() = SyncData(
            settings, secrets, apps, defaults, artwork, { journal }, { journal = it }, FakePlex, FakeGoogle,
            remotes = this, updates = updates, held = held,
        )

        suspend fun send(peer: Tv) = sync.export(peer.name, setOf(owner), true)

        suspend fun receive(peer: Tv, payload: String, preference: SyncPreference = SyncPreference.MERGE) =
            sync.receive(peer.name, payload, mapOf(owner to owner), true, preference)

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
            assertEquals(2, Json.decodeFromString<SyncPacket>(payload).schema)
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
        assertFalse(a.sync.exportHouse().contains(cdn))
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

        main.sync.forgetArtwork(baby)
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
        b.sync.receive(a.name, a.sync.export(b.name, setOf(owner, baby.value), true), links, true, SyncPreference.REMOTE)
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
        assertEquals(listOf("Ashley · PIN"), conflicts)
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
    fun simultaneousPinEditsWaitForOwnerAndDoNotLeakIntoTheJournal() = test { a, b ->
        pair(a, b)
        a.updatePin(pin)
        val replacement = pin.replace("s+Xx", "h+Xx")
        b.updatePin(replacement)
        val left = a.send(b)
        val right = b.send(a)
        assertEquals(listOf("Owner · PIN"), b.receive(a, left))
        assertEquals(listOf("Owner · PIN"), a.receive(b, right))
        assertEquals(replacement, b.settings.profiles.first().single().pinHash)
        assertEquals(pin, a.settings.profiles.first().single().pinHash)
        assertEquals(pin, b.sync.inspectProfiles(left).single().pinHash)
        b.receive(a, left, SyncPreference.REMOTE)
        a.receive(b, b.send(a))
        b.receive(a, right)
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        assertFalse(b.journal!!.contains(pin))
        a.updatePin(null)
        val clear = a.send(b)
        assertEquals(listOf("Owner · PIN"), b.receive(a, clear))
        assertEquals(pin, b.settings.profiles.first().single().pinHash)
        b.receive(a, clear, SyncPreference.REMOTE)
        assertNull(b.settings.profiles.first().single().pinHash)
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
        assertTrue(b.receive(a, clear, SyncPreference.LOCAL).isEmpty())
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
    fun houseExportCarriesSettingsButNoGrants() = test { a, b ->
        a.signIn("grant-owner")
        a.secrets.setGridApiKey(GridKey("house-grid"))
        a.settings.setBuiltInPlexPlayer(true)
        val house = a.sync.exportHouse()
        assertFalse(house.contains("grant-owner"))
        assertFalse(house.contains("house-grid"))
        assertFalse(house.contains("\"$STEAM\""))
        b.sync.receive(MAIN_USER, house, emptyMap(), true, SyncPreference.REMOTE)
        assertTrue(b.settings.settings.first().builtInPlexPlayer)
        assertNull(b.secrets.gridApiKey.first())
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
