package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat

data class ShelfEntry(val app: LaunchableApp, val lastLaunchedAt: Long?, val pinned: Boolean)

enum class AppOrder { A_TO_Z, MOST_USED }

private val byLabel = compareBy<LaunchableApp>({ it.label.lowercase() }, { it.packageName })

fun buildRecentShelf(
    apps: List<LaunchableApp>,
    stats: List<LaunchStat>,
    prefs: List<AppPref>,
    limit: Int = 20,
): List<ShelfEntry> {
    val prefByPackage = prefs.associateBy { it.packageName }
    val lastLaunched = stats.associate { it.itemKey to it.lastLaunchedAt }
    val visible = apps
        .filter { prefByPackage[it.packageName]?.hidden != true }
        .map { app ->
            ShelfEntry(app, lastLaunched[app.itemKey], prefByPackage[app.packageName]?.pinned == true)
        }
    val (pinned, rest) = visible.partition { it.pinned }
    val (launched, unlaunched) = rest.partition { it.lastLaunchedAt != null }
    return (
        pinned.sortedBy { prefByPackage.getValue(it.app.packageName).pinOrder } +
            launched.sortedByDescending { it.lastLaunchedAt } +
            unlaunched.sortedWith(compareBy(byLabel) { it.app })
        ).take(limit)
}

fun sortApps(
    apps: List<LaunchableApp>,
    stats: List<LaunchStat>,
    prefs: List<AppPref>,
    order: AppOrder,
): List<LaunchableApp> {
    val hidden = prefs.filter { it.hidden }.map { it.packageName }.toSet()
    val visible = apps.filter { it.packageName !in hidden }
    return when (order) {
        AppOrder.A_TO_Z -> visible.sortedWith(byLabel)
        AppOrder.MOST_USED -> {
            val counts = stats.associate { it.itemKey to it.launchCount }
            visible.sortedWith(compareByDescending<LaunchableApp> { counts[it.itemKey] ?: 0 }.then(byLabel))
        }
    }
}
