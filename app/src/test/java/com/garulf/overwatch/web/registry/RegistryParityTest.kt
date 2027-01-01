package com.garulf.overwatch.web.registry

import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.stream.StreamOptions
import com.garulf.overwatch.stream.StreamingSettings
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistryParityTest {
    private val registry = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { true }, {})
    private val covered: Set<String> = registry.entries.flatMap { it.covers }.toSet()

    @Test
    fun separateAndroidUserCanOnlyEditLocalSettingsFromThePhone() {
        val secondary = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { true }, {}, managedSecondary = true)
        for (id in listOf("display.interfaceStyle", "appearance.lowEffects", "weather.location", "plex.builtInPlayer", "plex.liveTv",
            "plex.liveFree", "plex.liveTuner", "plex.liveChangeOnRest", "moonlight.host", "statusBar.enabled", "profiles.pickerRule", "notifications.showToasts", "apps.order")) {
            assertTrue(id, registry.entry(id) != null && secondary.entry(id) == null)
        }
        for (id in listOf("appearance.accent", "plex.account", "moonlight.pairing", "notifications.access", "statusBar.overlayAccess")) {
            assertTrue(id, secondary.entry(id) != null)
        }
    }

    private fun isCovered(path: String, keys: Set<String>): Boolean =
        keys.any { key -> path == key || path.startsWith("$key.") }

    private fun fieldsOf(type: Class<*>) = type.declaredFields.filterNot {
        it.isSynthetic || Modifier.isStatic(it.modifiers) || it.name == "Companion"
    }

    private fun actionPaths(type: Class<*>, prefix: String = ""): List<String> = fieldsOf(type).flatMap { field ->
        val path = prefix + field.name
        if (field.type.name.endsWith("Actions")) actionPaths(field.type, "$path.") else listOf(path)
    }

    @Test
    fun allActionsCovered() {
        val uncovered = actionPaths(SettingsActions::class.java).filterNot { isCovered(it, covered + TV_ONLY.keys) }
        assertTrue("No registry entry or TV_ONLY reason for: $uncovered", uncovered.isEmpty())
    }

    private val settingsFieldEntries = mapOf(
        "location" to "weather.location",
        "unit" to "weather.unit",
        "lowEffects" to "appearance.lowEffects",
        "recentPortraits" to "appearance.recentPortraits",
        "appsOrder" to "apps.order",
        "plexServer" to "plex.account",
        "builtInPlexPlayer" to "plex.builtInPlayer",
        "liveTv" to "plex.liveTv",
        "liveFree" to "plex.liveFree",
        "liveTuner" to "plex.liveTuner",
        "liveChangeOnRest" to "plex.liveChangeOnRest",
        "steamIds" to "steam.id",
        "gameHost" to "moonlight.host",
        "youtubeChannels" to "youtube.channels",
        "profiles" to "profiles.list",
        "pickerRule" to "profiles.pickerRule",
        "uiSounds" to "appearance.uiSounds",
        "navigationSounds" to "appearance.navigationSounds",
        "youtubeAccountChannels" to "youtube.channels",
        "showToasts" to "notifications.showToasts",
        "noticeFamilies" to "notifications.family.SYSTEM",
        "statusBar.enabled" to "statusBar.enabled",
        "statusBar.opacity" to "statusBar.opacity",
        "statusBar.seconds" to "statusBar.seconds",
        "statusBar.excluded" to "statusBar.excluded",
        "statusBar.visibility" to "statusBar.visibility",
        "statusBar.systemOrder" to "statusBar.systemOrder",
        "statusBar.indicatorOrder" to "statusBar.indicatorOrder",
        "statusBar.overrides" to "statusBar.indicators",
        "display.interfaceStyle" to "display.interfaceStyle",
        "display.colorMode" to "display.colorMode",
        "display.featuredRow" to "display.featuredRow",
        "display.uiScale" to "display.uiScale",
        "display.screenSize" to "display.screenSize",
        "display.autoUiScale" to "display.autoUiScale",
        "display.autoScreenSize" to "display.autoScreenSize",
        "locks" to "profiles.locks",
        "streaming.client" to "moonlight.streamClient",
        "streaming.options.resolution" to "stream.resolution",
        "streaming.options.frameRate" to "stream.frameRate",
        "streaming.options.bitrateKbps" to "stream.bitrateKbps",
        "streaming.options.codec" to "stream.codec",
        "streaming.options.hdr" to "stream.hdr",
        "streaming.options.audio" to "stream.audio",
        "streaming.options.pacing" to "stream.pacing",
        "streaming.options.showStats" to "stream.showStats",
        "streaming.options.rumble" to "stream.rumble",
        "streaming.options.quickRecovery" to "stream.quickRecovery",
        "streaming.options.followTv" to "stream.followTv",
        "streaming.options.adaptiveRepair" to "stream.adaptiveRepair",
        "streaming.options.unmarkedTraffic" to "stream.unmarkedTraffic",
        "streaming.options.sdrTenBit" to "stream.sdrTenBit",
    )

    private fun settingPaths(): List<String> = fieldsOf(LauncherSettings::class.java).flatMap { field ->
        when (field.type) {
            StatusSettings::class.java -> fieldsOf(StatusSettings::class.java).map { "${field.name}.${it.name}" }
            DisplaySettings::class.java -> fieldsOf(DisplaySettings::class.java).map { "${field.name}.${it.name}" }
            StreamingSettings::class.java -> listOf("${field.name}.client") +
                fieldsOf(StreamOptions::class.java).map { "${field.name}.options.${it.name}" }
            else -> listOf(field.name)
        }
    }

    @Test
    fun allSettingsCovered() {
        val unmapped = settingPaths().filter { it !in settingsFieldEntries }
        assertTrue("No registry entry mapped for settings: $unmapped", unmapped.isEmpty())
        val broken = settingsFieldEntries.filter { (path, id) ->
            val entry = registry.entry(id)
            entry == null || !isCovered("settings.$path", entry.covers)
        }
        assertTrue("These settings are not covered by their entry: ${broken.keys}", broken.isEmpty())
    }

    @Test
    fun noStaleSettingMapping() {
        val real = settingPaths().toSet()
        assertEquals(emptySet<String>(), settingsFieldEntries.keys - real)
    }

    @Test
    fun noStaleTvOnly() {
        val paths = actionPaths(SettingsActions::class.java).toSet()
        val stale = TV_ONLY_ACTIONS.keys.filter { key -> paths.none { it == key || it.startsWith("$key.") } }
        assertTrue("TV_ONLY keys that match no field: $stale", stale.isEmpty())
    }

    @Test
    fun everyCoversKeyIsReal() {
        val real = actionPaths(SettingsActions::class.java) + settingPaths().map { "settings.$it" }
        val bogus = registry.entries.flatMap { entry ->
            entry.covers.filter { key -> real.none { it == key || it.startsWith("$key.") } }.map { "${entry.id}: $it" }
        }
        assertTrue("covers keys that match no action or setting: $bogus", bogus.isEmpty())
    }

    @Test
    fun entryIdsAreUnique() {
        val ids = registry.entries.map { it.id }
        assertEquals(emptyList<String>(), ids.groupBy { it }.filterValues { it.size > 1 }.keys.toList())
    }
}
