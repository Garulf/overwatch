package com.garulf.overwatch.sync.media

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.plex.parseSessions
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val episode = Track("org.example.newplayer", "a".repeat(64), "episode-3", "The third episode", 600_000L)
private const val SOURCE = "source-tv"
private const val DEST = "target-tv"
private val first = Playback("source", episode, PlayerState.PLAYING, 12_000L, canStop = true)
private val second = first.copy(token = "target")
private val rooms = mapOf(SOURCE to "Bedroom", DEST to "Living room", "other" to "Den")

private class FakePlayer : Players {
    var installed = true
    var canOpen = true
    var access = true
    var viewerReady: (String) -> Boolean = { true }
    var beforeStop: () -> Unit = {}
    var delayOpen = false
    lateinit var finishOpen: () -> Unit
    var current = emptyList<Playback>()
    val opened = mutableListOf<Offer>()
    val stops = mutableListOf<Any>()
    val seeks = mutableListOf<Long>()
    var seekWorks = true
    var expected: String? = null
    var resumable = true
    var resumeRule: (Offer) -> Boolean = { resumable && it.canResume }
    override fun resumes(offer: Offer) = resumeRule(offer)
    override fun canControl(viewer: String) = access && viewerReady(viewer)
    override fun matchesDestination(token: Any) = expected == null || token == expected
    var localPlayer: LocalPlayer? = null
    override fun target(track: Track) = if (installed) localPlayer ?: LocalPlayer(track.packageName, "New Player") else null
    override fun sessions(): List<Playback>? = current.takeIf { access }
    override fun open(offer: Offer, valid: () -> Boolean, started: (Boolean) -> Unit) {
        finishOpen = {
            val current = valid()
            if (current) opened.add(offer)
            started(current && canOpen)
        }
        if (!delayOpen) finishOpen()
    }
    override fun cancelOpen() = Unit
    override fun seek(session: Playback, positionMs: Long, valid: () -> Boolean): Boolean {
        if (!valid()) return false
        seeks.add(positionMs)
        return seekWorks
    }

    override fun stop(session: Playback, valid: () -> Boolean): Boolean {
        beforeStop()
        if (!valid()) return false
        stops.add(session.token)
        return true
    }
}

private class TVs(initial: Playback = first) {
    private data class Message(val from: String, val to: String, val packet: Packet)

    val source = FakePlayer().apply { current = listOf(initial) }
    val destination = FakePlayer()
    val notices = mutableListOf<String>()
    private val traffic = mutableListOf<Message>()
    private val queue = ArrayDeque<Message>()
    private val files = mutableMapOf<String, Bookmark>()
    private var time = 0L
    private fun engine(name: String, player: FakePlayer) = TransferEngine(
        player,
        { time },
        { to, body ->
            val json = Json.encodeToString<Packet>(body)
            val message = Message(name, to, Json.decodeFromString<Packet>(json))
            queue.addLast(message)
            traffic.add(message)
        },
        notices::add,
        { viewer, bookmark ->
            if (bookmark == null) files.remove(viewer) else files[viewer] = bookmark
        },
    )
    val a = engine(SOURCE, source)
    val b = engine(DEST, destination)
    val confirmation get() = traffic.mapNotNull { it.packet as? Packet.Confirm }.lastOrNull()
    val card get() = requireNotNull(b.card.value)

    init {
        b.update("viewer", rooms.filterKeys { it == SOURCE }, true)
        a.update("viewer", rooms - SOURCE, true)
        deliver()
    }

    fun deliver() {
        while (queue.isNotEmpty()) {
            val m = queue.removeFirst()
            when (m.to) {
                SOURCE -> a.receive(m.from, m.packet)
                DEST -> b.receive(m.from, m.packet)
            }
        }
    }

    fun resume() {
        b.resume(card)
        deliver()
    }

    fun advance(ms: Long) {
        time += ms
        listOf(source, destination).forEach { player ->
            player.current = player.current.map {
                if (it.state != PlayerState.PLAYING) it else it.copy(positionMs = it.positionMs?.plus(ms))
            }
        }
    }

    fun play(session: Playback = second) {
        destination.current = listOf(session)
        b.tick()
        advance(1_000L)
        b.tick()
    }

    fun saved() = files["viewer"]
}

class TransferEngineTest {
    @Test
    fun bookmarkShowsWhenThePersonBecomesActive() {
        val engine = TransferEngine(FakePlayer(), { 0L }, { _, _ -> }, {}, { _, _ -> })
        val offer = Offer(newId(), episode, 12_000L, playing = true, canStop = true)
        engine.update("viewer", rooms, true)
        engine.restore("viewer", Bookmark(SOURCE, "Bedroom", offer))
        val card = checkNotNull(engine.card.value)
        assertFalse(card.live)
        assertEquals("Last watched in Bedroom", card.detail)
    }

    @Test
    fun aTargetThatCannotResumeOpensWithoutStoppingTheSource() = with(TVs()) {
        destination.resumable = false
        b.tick()
        assertEquals("Open in New Player", card.action)
        resume()
        play()
        deliver()
        assertEquals(episode, destination.opened.single().track)
        assertNull(confirmation)
        assertTrue(source.stops.isEmpty())
        assertFalse(a.busy)
    }

    @Test
    fun genericPlayerStopsExactlyOnceAfterMatchingProgressAndAcknowledgesActualStop() = with(TVs()) {
        assertEquals("Resume here", card.action)
        assertEquals("Bedroom", card.room)
        assertEquals("New Player", card.app)
        assertFalse(card.detail.isBlank())
        assertTrue(card.live)
        assertEquals(12_000L, card.positionMs)
        assertTrue(destination.opened.isEmpty())
        resume()
        assertEquals(episode, destination.opened.single().track)
        assertTrue(source.stops.isEmpty())
        destination.current = listOf(second.copy(state = PlayerState.BUFFERING))
        b.tick()
        deliver()
        assertNull(confirmation)
        play()
        val packet = checkNotNull(confirmation)
        a.receive("other", packet)
        assertTrue(source.stops.isEmpty())
        deliver()
        assertEquals(listOf("source"), source.stops)
        a.receive(DEST, packet)
        assertEquals(1, source.stops.size)
        assertTrue(b.busy)
        source.current = emptyList()
        a.tick()
        deliver()
        assertFalse(b.busy)
        assertNull(b.card.value)
        assertNull(saved())
        assertTrue(notices.isEmpty())
    }

    @Test
    fun builtInPlaybackUsesTheReceivingPlayerForLiveAndSavedCards() {
        val track = episode.copy(packageName = BUILT_IN_PLEX, id = "405", server = "server", account = "c".repeat(64))
        with(TVs(first.copy(track = track))) {
            destination.localPlayer = LocalPlayer(PLEX_PACKAGE, "Plex")
            destination.resumeRule = { resumesHere(it, builtIn = false) }
            b.tick()
            assertTrue(card.live)
            assertEquals(PLEX_PACKAGE, card.packageName)
            assertEquals("Open in Plex", card.action)
            b.update("viewer", emptyMap(), true)
            assertFalse(card.live)
            assertEquals(PLEX_PACKAGE, card.packageName)
            assertEquals("plex:405", card.itemKey)
            assertEquals(track, saved()?.offer?.track)
        }
    }

    @Test
    fun aPlexAppOfferResumesInTheBuiltInPlayerWithoutStoppingTheSource() {
        val app = episode.copy(packageName = PLEX_PACKAGE, id = "405", server = "server", account = "c".repeat(64))
        with(TVs(first.copy(track = app))) {
            destination.localPlayer = LocalPlayer(BUILT_IN_PLEX, "Overwatch")
            destination.resumeRule = { resumesHere(it, builtIn = true) }
            b.tick()
            assertEquals("Resume here", card.action)
            assertEquals(BUILT_IN_PLEX, card.packageName)
            assertEquals("plex:405", card.itemKey)
            resume()
            play(second.copy(track = app.copy(packageName = BUILT_IN_PLEX, signer = "b".repeat(64))))
            deliver()
            assertTrue(notices.isEmpty())
            assertFalse(b.busy)
            assertNull(confirmation)
            assertTrue(source.stops.isEmpty())
        }
    }

    @Test
    fun aPlayerThatOnlySupportsPauseKeepsPlaying() = with(TVs(first.copy(canStop = false))) {
        assertTrue(card.detail.contains("keep playing"))
        resume()
        play()
        deliver()
        assertNull(confirmation)
        assertTrue(source.stops.isEmpty())
    }

    @Test
    fun sourceThatIgnoresStopReportsUnconfirmedAndNeverRetries() = with(TVs()) {
        resume()
        play()
        deliver()
        source.current = listOf(first.copy(state = PlayerState.PAUSED))
        advance(6_000L)
        a.tick()
        b.tick()
        deliver()
        assertEquals(1, source.stops.size)
        assertTrue(notices.single().contains("may still be running"))
    }

    @Test
    fun resumeSeeksOnlyTheRightItemAndWaitsForItsActualPosition() = with(TVs()) {
        resume()
        play(second.copy(positionMs = 0L, canSeek = true))
        deliver()
        assertEquals(listOf(12_000L), destination.seeks)
        assertTrue(source.stops.isEmpty())
        play()
        deliver()
        assertEquals(1, source.stops.size)
    }

    @Test
    fun failedSeekOrMissingPositionDoesNotStopPlayback() {
        listOf(second.copy(positionMs = null), second.copy(positionMs = 0, canSeek = true)).forEach { playback ->
            with(TVs()) {
                destination.seekWorks = false
                resume()
                play(playback)
                advance(TRANSFER_MS)
                b.tick()
                deliver()
                assertTrue(source.stops.isEmpty())
            }
        }
    }

    @Test
    fun oldSessionCannotStopNewPlaybackEvenOnSameController() {
        listOf<(TVs) -> Unit>(
            { it.a.interrupted(first.token) },
            { it.source.current = listOf(first.copy(track = episode.copy(id = "episode-4"))) },
            { it.source.current = listOf(first.copy(token = "replaced")) },
            { it.source.current = listOf(first.copy(positionMs = 0)) },
            { it.source.current = listOf(first.copy(canStop = false)) },
            { it.source.access = false },
            { it.a.update("another", rooms - SOURCE, true) },
            { it.a.update(null, rooms - SOURCE, true) },
            { it.a.update("viewer", emptyMap(), true) },
            { it.a.update("viewer", rooms - SOURCE, false) },
            { it.advance(TRANSFER_MS) },
        ).forEach { change ->
            with(TVs()) {
                resume()
                play()
                assertNotNull(confirmation)
                change(this)
                deliver()
                assertTrue(source.stops.isEmpty())
            }
        }
    }

    @Test
    fun stopRechecksViewerAccessAndDeadlineAfterReadingTheController() {
        listOf<(TVs) -> Unit>(
            { tv -> tv.source.viewerReady = { it == "another" } },
            { it.source.access = false },
            { it.advance(TRANSFER_MS) },
            { it.a.interrupted(first.token) },
        ).forEach { change ->
            with(TVs()) {
                resume()
                play()
                val packet = checkNotNull(confirmation)
                source.beforeStop = { change(this) }
                deliver()
                source.viewerReady = { true }
                source.access = true
                a.receive(DEST, packet)
                assertTrue(source.stops.isEmpty())
                assertFalse(a.busy)
            }
        }
    }

    @Test
    fun delayedBrowserCallbackCannotLaunchAfterCancellationRevocationOrTimeout() {
        listOf<(TVs) -> Unit>(
            { it.b.forget(SOURCE) },
            { it.b.update("another", rooms - DEST, true) },
            { tv -> tv.destination.viewerReady = { it == "another" } },
            { it.destination.access = false },
            { it.advance(TRANSFER_MS) },
        ).forEach { change ->
            with(TVs()) {
                destination.delayOpen = true
                resume()
                change(this)
                destination.finishOpen()
                deliver()
                assertTrue(destination.opened.isEmpty())
                assertFalse(b.busy)
                assertTrue(source.stops.isEmpty())
            }
        }
    }

    @Test
    fun mismatchedPlaybackDoesNotSeekOrStop() {
        listOf(
            second.copy(track = episode.copy(id = "other")),
            second.copy(track = episode.copy(packageName = "fake.example.player")),
            second.copy(track = episode.copy(account = "d".repeat(64))),
            second.copy(track = episode.copy(signer = "c".repeat(64))),
            second.copy(track = episode.copy(durationMs = 100_000L)),
            second.copy(track = episode.copy(uriHash = "b".repeat(64))),
            second.copy(state = PlayerState.PAUSED),
            second.copy(state = PlayerState.BUFFERING),
            second.copy(track = null),
            second.copy(speed = 0f),
        ).forEach { other ->
            with(TVs()) {
                resume()
                play(other.copy(canSeek = true))
                deliver()
                assertTrue(source.stops.isEmpty())
                assertTrue(destination.seeks.isEmpty())
            }
        }
    }

    @Test
    fun multiplePlayersAmbiguousOrAlreadyPlayingOnDestinationRejectsTransfer() {
        with(TVs()) {
            destination.current = listOf(second)
            resume()
            assertTrue(destination.opened.isEmpty())
            assertTrue(source.stops.isEmpty())
        }
        with(TVs()) {
            resume()
            destination.current = listOf(second, second.copy(token = "other"))
            b.tick()
            advance(1_000L)
            b.tick()
            deliver()
            assertTrue(source.stops.isEmpty())
        }
    }

    @Test
    fun notificationRevocationOrViewerChangeDuringBufferingClearsCardAndCancels() {
        listOf<(TVs) -> Unit>(
            { it.b.update("viewer", rooms - DEST, false) },
            { it.b.update("different", rooms - DEST, true) },
            { it.b.forget(SOURCE) },
        ).forEach { change ->
            with(TVs()) {
                resume()
                change(this)
                assertNull(b.card.value)
                play()
                deliver()
                assertTrue(source.stops.isEmpty())
            }
        }
    }

    @Test
    fun anotherControllerFromTheSameAppCannotTriggerStop() = with(TVs()) {
        destination.expected = "another-controller"
        resume()
        play()
        deliver()
        assertTrue(source.stops.isEmpty())
        assertFalse(a.busy)
    }

    @Test
    fun aPlayerThatIgnoresSeekCannotCoincidentallyTriggerStop() = with(TVs()) {
        resume()
        play(second.copy(positionMs = 0, canSeek = true))
        advance(11_000)
        b.tick()
        advance(1_000)
        b.tick()
        deliver()
        assertTrue(source.stops.isEmpty())
    }

    @Test
    fun disconnectionAndAProfileSwitchCannotRelabelOngoingPlayback() = with(TVs()) {
        a.update("viewer", emptyMap(), true)
        b.update("different", rooms - DEST, true)
        a.update("different", rooms - SOURCE, true)
        deliver()
        assertNull(b.card.value)
    }

    @Test
    fun unresolvableOffersAndCredentialsNeverReachThePlayer() {
        listOf("https://example.com?token=forbidden", "../data/file", "content:provider", "file:local", "", "a".repeat(257)).forEach { id ->
            with(TVs(first.copy(track = episode.copy(id = id)))) { assertNull(b.card.value) }
        }
        with(TVs()) {
            val stale = card
            destination.installed = false
            b.tick()
            assertNull(b.card.value)
            b.resume(stale)
            deliver()
            assertTrue(destination.opened.isEmpty())
        }
    }

    @Test
    fun launchFailureAndStaleConfirmationLeaveTheOriginalAlone() {
        with(TVs()) {
            destination.canOpen = false
            resume()
            play()
            deliver()
            assertTrue(source.stops.isEmpty())
        }
        with(TVs()) {
            resume()
            advance(TRANSFER_MS)
            play()
            deliver()
            assertTrue(source.stops.isEmpty())
        }
    }

    @Test
    fun bookmarkSurvivesDisconnectionWithoutSendingAnyStop() = with(TVs()) {
        val seen = checkNotNull(saved())
        b.update("viewer", emptyMap(), true)
        assertFalse(card.live)
        b.update("another", emptyMap(), true)
        b.restore("viewer", seen)
        assertNull(b.card.value)
        b.update("viewer", emptyMap(), true)
        b.restore("viewer", seen)
        resume()
        play()
        deliver()
        assertNull(confirmation)
        assertEquals(episode, destination.opened.single().track)
        assertTrue(source.stops.isEmpty())
    }

    @Test
    fun sourceOffersExpireAndRememberOnlyAnUnfinishedItem() = with(TVs()) {
        advance(30_000)
        b.tick()
        assertFalse(card.live)
        a.tick()
        deliver()
        assertTrue(card.live)
        advance(557_500)
        a.tick()
        deliver()
        assertNull(b.card.value)
        assertNull(saved())
    }

    @Test
    fun twoDestinationsCannotClaimOneSession() = with(TVs()) {
        val offer = card.id
        resume()
        a.receive("other", Packet.Request(offer, newId()))
        play()
        deliver()
        assertEquals(listOf("source"), source.stops)
    }

    @Test
    fun noOffsetOpensWithoutClaimingResumeOrIssuingStop() = with(TVs(first.copy(positionMs = null))) {
        assertEquals("Open in New Player", card.action)
        resume()
        play()
        deliver()
        assertTrue(source.stops.isEmpty())
    }

    @Test
    fun youtubeAcceptsAnIdOrCanonicalWatchUrlButNeverNavigatesAnArbitraryUri() {
        assertEquals("X_JN8dI8o80", youtubeMediaId("X_JN8dI8o80"))
        assertEquals("X_JN8dI8o80", youtubeMediaId("https://www.youtube.com/watch?v=X_JN8dI8o80&t=60"))
        assertEquals("X_JN8dI8o80", youtubeMediaId("https://youtu.be/X_JN8dI8o80"))
        assertNull(youtubeMediaId("https://example.com/watch?v=X_JN8dI8o80"))
        assertNull(youtubeMediaId("https://youtube.com.evil/watch?v=X_JN8dI8o80"))
    }

    @Test
    fun plexRequiresExactUserAndLiveSessionAndOnlyOpensMatchingShow() {
        val session = parseSessions(
            """{"MediaContainer":{"Metadata":[{"type":"episode","ratingKey":"405","grandparentRatingKey":"98",
                "index":2,"viewOffset":12000,"User":{"id":9},"Player":{"machineIdentifier":"client"},"Session":{"id":"xyz"}}]}}""",
        ).single()
        val viewer = PlexViewer("server", 9, "c".repeat(64))
        fun match(sessions: List<PlexSession>) = matchingPlexSession(sessions, viewer, "/library/metadata/405", 12_000)
        assertEquals(session, match(listOf(session)))
        assertEquals("client", session.playerId)
        assertEquals("xyz", session.sessionId)
        assertNull(match(listOf(session.copy(userId = 10))))
        assertNull(match(listOf(session, session.copy(playerId = "ambiguous"))))
        assertNull(match(listOf(session.copy(sessionId = null))))
        val item = episode.copy(
            packageName = PLEX_PACKAGE, id = "405", server = viewer.machine, account = viewer.account, show = session.showKey,
        )
        assertEquals("plex://libraries/server/unmatched/tv/%2Flibrary%2Fmetadata%2F98", item.plexLink())
        assertFalse(Offer(newId(), item, 0, true, true).canResume)
    }
}
