package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat

const val HOME_APPS_ROW_LIMIT = 12

fun homeAppsRow(
    apps: List<LaunchableApp>,
    stats: List<LaunchStat>,
    prefs: List<AppPref>,
    limit: Int = HOME_APPS_ROW_LIMIT,
    includeUnpinned: Boolean = true,
): List<LaunchableApp> {
    val visible = sortApps(apps, stats, prefs, AppOrder.MOST_USED)
    val pinOrder = prefs.filter { it.pinned }.associate { it.packageName to it.pinOrder }
    val (pinned, rest) = visible.partition { it.packageName in pinOrder }
    val ordered = pinned.sortedBy { pinOrder.getValue(it.packageName) }
    return (if (includeUnpinned) ordered + rest else ordered).take(limit)
}
