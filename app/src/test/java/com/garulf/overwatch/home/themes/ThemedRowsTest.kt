package com.garulf.overwatch.home.themes

import com.garulf.overwatch.home.band.BandRow
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HOUR = 3_600_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ThemedRowsTest {
    private val owner = PlexViewer(OWNER_PROFILE, "server", null, true)
    private val viewer = MutableStateFlow<PlexViewer?>(owner)
    private val builtIn = MutableStateFlow(true)
    private val tick = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val requests = mutableListOf<ThemeRequest>()
    private val played = mutableListOf<List<String>>()
    private var clock = 10 * HOUR
    private var reachable = true
    private var streaming = false
    private var shown = emptyList<BandRow>()

    private fun themeRow(hour: Long) = ThemedRow(
        RowSubject.Theme(MOVIE_THEMES[hour.toInt() % MOVIE_THEMES.size]),
        listOf(plexItem("$hour")),
    )

    private val rows = ThemedRows(
        viewer = viewer,
        builtInPlayer = builtIn,
        choose = { _, request ->
            requests += request
            if (reachable) listOf(themeRow(request.hour)) else null
        },
        all = { _, _, _ -> if (reachable) listOf(plexItem("1"), plexItem("2")) else null },
        play = { _, movies -> played.add(movies.map(PlexItem::ratingKey)) },
        library = { emptyList() },
        mayBeStreaming = { streaming },
        now = { clock },
        zone = { ZoneOffset.UTC },
    )

    private fun TestScope.watch(options: ThemeOptions = ThemeOptions()) {
        backgroundScope.launch { rows.observe(options, tick).collect { shown = it } }
        runCurrent()
    }

    private fun TestScope.hourLater() {
        clock += HOUR
        tick.tryEmit(Unit)
        runCurrent()
    }

    private fun movies() = shown.flatMap { row -> row.cards.mapNotNull { it.media?.ratingKey } }

    @Test
    fun rowsChangeOncePerHourAndRememberTheLastOnes() = runTest {
        watch()
        assertEquals(listOf("10"), movies())
        clock += HOUR / 2
        tick.tryEmit(Unit)
        runCurrent()
        assertEquals(1, requests.size)
        clock += HOUR / 2
        tick.tryEmit(Unit)
        runCurrent()
        assertEquals(listOf("11"), movies())
        assertEquals(setOf(themeRow(10).id), requests.last().previous)
    }

    @Test
    fun rowsHoldStillWhileSomeoneBrowsesThem() = runTest {
        watch()
        rows.browsing(true)
        hourLater()
        hourLater()
        assertEquals(listOf("10"), movies())
        rows.browsing(false)
        runCurrent()
        assertEquals(listOf("12"), movies())
        assertEquals(listOf(10L, 12L), requests.map { it.hour })
    }

    @Test
    fun theOldRowsStayWhenPlexIsUnreachableAndTheNextTickRetries() = runTest {
        watch()
        reachable = false
        hourLater()
        assertEquals(listOf("10"), movies())
        reachable = true
        tick.tryEmit(Unit)
        runCurrent()
        assertEquals(listOf("11"), movies())
    }

    @Test
    fun nothingLoadsDuringAStream() = runTest {
        streaming = true
        watch()
        assertTrue(requests.isEmpty() && shown.isEmpty())
        streaming = false
        tick.tryEmit(Unit)
        runCurrent()
        assertEquals(listOf("10"), movies())
    }

    @Test
    fun anotherViewerNeverSeesTheseRows() = runTest {
        watch()
        reachable = false
        viewer.value = owner.copy(user = "kid", admin = false)
        runCurrent()
        assertTrue(shown.isEmpty())
        viewer.value = null
        runCurrent()
        assertTrue(shown.isEmpty())
        assertFalse(rows.shuffle(themeRow(10).id))
    }

    @Test
    fun turningBothSwitchesOffAsksPlexForNothing() = runTest {
        watch(ThemeOptions(themes = false, collections = false))
        assertTrue(shown.isEmpty() && requests.isEmpty())
    }

    @Test
    fun shuffleNeedsTheBuiltInPlayer() = runTest {
        watch()
        assertEquals(BandTarget.Shuffle(themeRow(10).id), shown.single().cards.first().target)
        assertEquals(2, shown.single().cards.size)
        builtIn.value = false
        runCurrent()
        assertEquals(listOf("10"), shown.single().cards.map { it.media?.ratingKey })
    }

    @Test
    fun shufflePlaysEverythingThatFitsOrAtLeastTheRow() = runTest {
        watch()
        val id = themeRow(10).id
        assertTrue(rows.shuffle(id))
        reachable = false
        assertTrue(rows.shuffle(id))
        assertEquals(listOf(listOf("1", "2"), listOf("10")), played)
        assertFalse(rows.shuffle(ThemedRowId("gone", "Gone")))
    }
}
