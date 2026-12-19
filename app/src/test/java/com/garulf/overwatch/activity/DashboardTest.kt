package com.garulf.overwatch.activity

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStatus
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardTest {
    private val zone = ZoneId.of("America/New_York")
    private val now = Instant.parse("2026-11-02T04:30:00Z")
    private val today = now.atZone(zone).toLocalDate()
    private val day = today.toEpochDay()
    private val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    private val weekStart = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun app(pkg: String) = LaunchableApp(pkg, "Main", pkg.uppercase(), true)
    private fun game(id: Int, played: Long?) = SteamGame(id, "Game $id", 1000, 150, played)

    @Test
    fun periodsUseLocalCalendarDaysAndOnlyDatedDistinctSteamGames() {
        val data = Dashboard(
            local = null, apps = null, steamStatus = SteamStatus.Ready,
            games = listOf(
                game(1, weekStart - 1), game(2, weekStart), game(3, start), game(3, start - 1),
                game(4, null), game(5, now.toEpochMilli() + 1), game(6, now.toEpochMilli()),
            ),
        )
        fun ids(period: Period) = data.summarize(period, now, zone).games.map { it.appId }

        assertEquals(listOf(6, 3), ids(Period.TODAY))
        assertEquals(listOf(6, 3, 2), ids(Period.WEEK))
        assertEquals(listOf(6, 3, 2, 1), ids(Period.MONTH))
    }

    @Test
    fun ranksOnlyVisiblePackagesOnceAndSumsDailyWatchTimeInsideThePeriod() {
        val local = LocalActivity(
            enabledAt = 1L,
            days = mapOf(
                day + 1 to DailyTotals(1_000),
                day to DailyTotals(15_000, mapOf("b" to 2, "a" to 1, "hidden" to 9)),
                day - 6 to DailyTotals(35_000, mapOf("a" to 1)),
                day - 7 to DailyTotals(60_000, mapOf("a" to 3)),
                day - 30 to DailyTotals(99_000, mapOf("b" to 10)),
            ),
        )
        val data = Dashboard(local, listOf(app("b"), app("a"), app("a")), null, SteamStatus.NotSetUp)
        val daily = data.summarize(Period.TODAY, now, zone)
        val weekly = data.summarize(Period.WEEK, now, zone)
        val monthly = data.summarize(Period.MONTH, now, zone)

        assertEquals(listOf(AppCount("B", 2), AppCount("A", 1)), daily.apps)
        assertEquals(listOf(AppCount("A", 2), AppCount("B", 2)), weekly.apps)
        assertEquals(listOf(AppCount("A", 5), AppCount("B", 2)), monthly.apps)
        assertEquals(listOf(15_000L), daily.dailyWatchMs)
        assertEquals(listOf(35_000L, 0L, 0L, 0L, 0L, 0L, 15_000L), weekly.dailyWatchMs)
        assertEquals(110_000L, monthly.dailyWatchMs.sum())
    }

    @Test
    fun durationDoesNotRoundShortPlaybackUpToMinutes() {
        assertEquals("0m", watchDuration(0))
        assertEquals("<1s", watchDuration(500))
        assertEquals("59s", watchDuration(59_999))
        assertEquals("1m", watchDuration(60_000))
        assertEquals("2h 10m", watchDuration(7_800_000))
    }
}
