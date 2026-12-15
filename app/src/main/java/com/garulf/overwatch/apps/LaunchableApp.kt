package com.garulf.overwatch.apps

import kotlinx.serialization.Serializable

@Serializable
data class LaunchableApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isLeanback: Boolean,
    val lastUpdateTime: Long = 0,
    val isGame: Boolean = false,
) {
    val itemKey: String get() = "app:$packageName"

    fun artKey(kind: ArtKind) = AppArtKey(packageName, kind, lastUpdateTime, label)
}

fun mergeLaunchables(
    leanback: List<LaunchableApp>,
    launcher: List<LaunchableApp>,
    selfPackage: String,
): List<LaunchableApp> {
    val byPackage = LinkedHashMap<String, LaunchableApp>()
    leanback.forEach { byPackage.putIfAbsent(it.packageName, it) }
    launcher.forEach { byPackage.putIfAbsent(it.packageName, it) }
    return byPackage.values
        .filter { it.packageName != selfPackage }
        .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
}
