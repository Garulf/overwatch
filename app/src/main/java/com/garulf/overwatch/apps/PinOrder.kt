package com.garulf.overwatch.apps

import com.garulf.overwatch.data.AppPref

private fun List<AppPref>.pinnedInOrder(): List<AppPref> = filter { it.pinned }.sortedBy { it.pinOrder }

private fun List<AppPref>.renumbered(): List<AppPref> = mapIndexed { index, pref -> pref.copy(pinOrder = index) }

private fun changedRows(before: List<AppPref>, after: List<AppPref>): List<AppPref> =
    after.filter { it !in before }

fun pin(prefs: List<AppPref>, packageName: String, profileId: String): List<AppPref> {
    val existing = prefs.firstOrNull { it.packageName == packageName }
    if (existing?.pinned == true) return emptyList()
    val pinned = (existing ?: AppPref(profileId, packageName, pinned = false, hidden = false, pinOrder = 0))
        .copy(pinned = true, pinOrder = prefs.pinnedInOrder().size)
    return listOf(pinned)
}

fun unpin(prefs: List<AppPref>, packageName: String): List<AppPref> {
    val pinned = prefs.pinnedInOrder()
    if (pinned.none { it.packageName == packageName }) return emptyList()
    val remaining = pinned.filter { it.packageName != packageName }.renumbered()
    val unpinned = pinned.first { it.packageName == packageName }.copy(pinned = false, pinOrder = 0)
    return changedRows(pinned, remaining) + unpinned
}

fun movePinned(prefs: List<AppPref>, packageName: String, delta: Int): List<AppPref> {
    val pinned = prefs.pinnedInOrder()
    val from = pinned.indexOfFirst { it.packageName == packageName }
    if (from < 0) return emptyList()
    val to = (from + delta).coerceIn(0, pinned.lastIndex)
    val reordered = pinned.toMutableList().apply { add(to, removeAt(from)) }.renumbered()
    return changedRows(pinned, reordered)
}

fun setHidden(prefs: List<AppPref>, packageName: String, hidden: Boolean, profileId: String): List<AppPref> {
    val existing = prefs.firstOrNull { it.packageName == packageName }
    if (!hidden) return listOfNotNull(existing?.takeIf { it.hidden }?.copy(hidden = false))
    val unpinned = unpin(prefs, packageName)
    val base = unpinned.firstOrNull { it.packageName == packageName }
        ?: existing
        ?: AppPref(profileId, packageName, pinned = false, hidden = false, pinOrder = 0)
    return unpinned.filter { it.packageName != packageName } + base.copy(hidden = true)
}

fun canMovePinned(pinnedOrder: List<String>, packageName: String, delta: Int): Boolean {
    val from = pinnedOrder.indexOf(packageName)
    return from >= 0 && from + delta in pinnedOrder.indices
}
