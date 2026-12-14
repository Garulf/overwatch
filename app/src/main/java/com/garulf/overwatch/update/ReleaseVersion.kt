package com.garulf.overwatch.update

data class ReleaseVersion(val base: String, val preview: Int?) {
    val code: Int get() = versionCodeOf(base, preview)
    val name: String get() = if (preview == null) base else "$base-rc.$preview"
}

// Same arithmetic as versionCodeOf in app/build.gradle.kts, which stamps the installed build.
fun versionCodeOf(version: String, preview: Int?): Int {
    val (major, minor, patch) = version.split('.').map(String::toInt)
    require(minor < 100 && patch < 100) { "versionCode has room for minor and patch up to 99, not $version" }
    val stable = (major * 10_000 + minor * 100 + patch) * 1_000
    if (preview == null) return stable
    require(preview in 1..999) { "preview number $preview is outside 1..999" }
    return stable - 1_000 + preview
}

private val VERSION = Regex("""(\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?""")

fun parseVersionName(name: String): ReleaseVersion? {
    val match = VERSION.matchEntire(name) ?: return null
    val (major, minor, patch) = match.groupValues.drop(1).take(3).map { it.toIntOrNull() ?: return null }
    val preview = match.groups[4]?.value?.let { it.toIntOrNull() ?: return null }
    if (minor >= 100 || patch >= 100) return null
    if (preview != null && preview !in 1..999) return null
    return ReleaseVersion("$major.$minor.$patch", preview)
}

fun assetVersion(fileName: String, extension: String): ReleaseVersion? {
    val prefix = "overwatch-"
    val suffix = ".$extension"
    if (!fileName.startsWith(prefix) || !fileName.endsWith(suffix)) return null
    return parseVersionName(fileName.removePrefix(prefix).removeSuffix(suffix))
}
