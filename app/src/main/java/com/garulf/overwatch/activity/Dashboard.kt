package com.garulf.overwatch.activity

import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.itemKey
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

internal enum class Period(val label: String, val days: Int) {
    TODAY("Today", 1), WEEK("Last 7 days", 7), MONTH("Last 30 days", HISTORY_DAYS),
}

internal data class AppCount(val name: String, val launches: Int)

internal data class Summary(
    val dailyWatchMs: List<Long>,
    val games: List<SteamGame>,
    val apps: List<AppCount>,
)

internal data class Dashboard(
    val local: LocalActivity?,
    val apps: List<LaunchableApp>?,
    val games: List<SteamGame>?,
    val steamStatus: SteamStatus,
) {
    fun summarize(period: Period, now: Instant, zone: ZoneId): Summary {
        val today = now.atZone(zone).toLocalDate()
        val first = today.minusDays(period.days - 1L)
        val days = (first.toEpochDay()..today.toEpochDay()).map { local?.days?.get(it) }
        val counts = mutableMapOf<String, Int>()
        for (day in days) {
            day?.launches?.forEach { (pkg, count) -> counts[pkg] = counts.getOrDefault(pkg, 0) + count }
        }
        val ranked = apps.orEmpty().distinctBy { it.packageName }.mapNotNull { app ->
            counts[app.packageName]?.let { AppCount(app.label, it) }
        }.sortedWith(compareByDescending<AppCount> { it.launches }.thenBy { it.name.lowercase() })

        val window = first.atStartOfDay(zone).toInstant().toEpochMilli()..now.toEpochMilli()
        val played = games.orEmpty().filter { game -> game.lastPlayedAt?.let { it in window } == true }
            .sortedWith(compareByDescending<SteamGame> { it.lastPlayedAt }.thenBy { it.name.lowercase() })
            .distinctBy { it.appId }
        return Summary(days.map { it?.watchMs ?: 0L }, played, ranked)
    }
}

class ActivityActions internal constructor(
    internal val profile: ProfileId,
    internal val viewer: StateFlow<ProfileId?>,
    internal val dashboard: () -> Flow<Dashboard>,
    internal val setEnabled: (Boolean) -> Unit,
)

internal fun AppContainer.activityActions(
    profile: ProfileId,
    scope: CoroutineScope,
    showMessage: (String) -> Unit,
) = ActivityActions(
    profile = profile,
    viewer = mediaViewer,
    dashboard = {
        val apps = combine(appRepository.apps, database.appPrefDao().observe(profile.value)) { installed, prefs ->
            val hidden = prefs.filter { it.hidden }.mapTo(HashSet()) { it.packageName }
            installed?.filterNot { it.packageName in hidden }
        }
        val games = combine(steamRepository.games(profile), gameLists.observe(profile)) { library, lists ->
            library?.filterNot { it.itemKey in lists.hidden }
        }
        combine(activityStore.observe(profile), apps, games, steamRepository.status(profile)) { local, visible, library, status ->
            val available = when (status) {
                SteamStatus.NotSetUp, SteamStatus.Private, SteamStatus.KeyRejected -> null
                else -> library
            }
            Dashboard(local, visible, available, status)
        }.flowOn(Dispatchers.Default)
    },
    setEnabled = { enabled ->
        scope.launch {
            try {
                activityStore.setEnabled(profile, enabled)
            } catch (_: IOException) {
                showMessage("Couldn’t change daily totals on this TV.")
            }
        }
    },
)
