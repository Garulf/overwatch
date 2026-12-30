package com.garulf.overwatch.web.registry

import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.COLOR_MODE_TITLE
import com.garulf.overwatch.settings.ui.FEATURED_ROW_SUBTITLE
import com.garulf.overwatch.settings.ui.FEATURED_ROW_TITLE
import com.garulf.overwatch.settings.ui.INTERFACE_STYLE_TITLE
import com.garulf.overwatch.settings.ui.RECENT_PORTRAITS_SUBTITLE
import com.garulf.overwatch.settings.ui.RECENT_PORTRAITS_TITLE
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.familyRows
import com.garulf.overwatch.shelf.AppOrder
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun toggleEntry(
    id: String,
    category: SettingsCategory,
    label: String,
    covers: Set<String>,
    subtitle: String? = null,
    gate: Gate = Gate.AREA,
    read: (LauncherSettings) -> Boolean,
    write: suspend (EntryContext, Boolean) -> Unit,
) = SettingEntry(
    id = id,
    category = category,
    label = label,
    subtitle = subtitle,
    gate = gate,
    scope = Scope.DEVICE,
    kind = Kind.Toggle,
    covers = covers,
    read = { ctx -> ctx.settings.json { JsonPrimitive(read(it)) } },
    write = toggleWrite(write),
)

private fun sliderEntry(
    id: String,
    label: String,
    values: List<Int>,
    autoId: String,
    covers: Set<String>,
    read: (DisplaySettings) -> Int,
    write: (EntryContext, Int) -> Unit,
): SettingEntry {
    val step = values[1] - values[0]
    return SettingEntry(
        id = id,
        category = SettingsCategory.DISPLAY,
        label = label,
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.Slider(values.first(), values.last(), step, autoId),
        covers = covers,
        read = { ctx -> ctx.settings.json { JsonPrimitive(read(it.display)) } },
        write = sliderWrite(values.first(), values.last(), step) { ctx, value -> write(ctx, value) },
    )
}

internal inline fun <reified E : Enum<E>> enumOptions(label: (E) -> String): List<Kind.Option> =
    enumValues<E>().map { Kind.Option(it.name, label(it)) }

private val interfaceStyles = enumOptions<InterfaceStyle> { it.label }
private val colorModes = enumOptions<ColorMode> { it.label }

private fun displayEntries() = listOf(
    SettingEntry(
        id = "display.interfaceStyle",
        category = SettingsCategory.DISPLAY,
        label = INTERFACE_STYLE_TITLE,
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.Choice(interfaceStyles),
        covers = setOf("setInterfaceStyle", "settings.display.interfaceStyle"),
        read = { ctx -> ctx.settings.json { JsonPrimitive(it.display.interfaceStyle.name) } },
        write = choiceWrite(interfaceStyles) { ctx, choice -> ctx.actions.setInterfaceStyle(InterfaceStyle.valueOf(choice)) },
    ),
    SettingEntry(
        id = "display.colorMode",
        category = SettingsCategory.DISPLAY,
        label = COLOR_MODE_TITLE,
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.Choice(colorModes),
        covers = setOf("setColorMode", "settings.display.colorMode"),
        read = { ctx -> ctx.settings.json { JsonPrimitive(it.display.colorMode.name) } },
        write = choiceWrite(colorModes) { ctx, choice -> ctx.actions.setColorMode(ColorMode.valueOf(choice)) },
    ),
    toggleEntry(
        "display.featuredRow", SettingsCategory.DISPLAY, FEATURED_ROW_TITLE,
        covers = setOf("setFeaturedRow", "settings.display.featuredRow"),
        subtitle = FEATURED_ROW_SUBTITLE,
        read = { it.display.featuredRow },
        write = { ctx, on -> ctx.actions.setFeaturedRow(on) },
    ),
    toggleEntry(
        "display.autoUiScale", SettingsCategory.DISPLAY, "Automatically scale user interface",
        covers = setOf("setAutoUiScale", "settings.display.autoUiScale"),
        read = { it.display.autoUiScale },
        write = { ctx, on -> ctx.actions.setAutoUiScale(on) },
    ),
    sliderEntry(
        "display.uiScale", "UI scale", DisplaySettings.uiScales, "display.autoUiScale",
        covers = setOf("setUiScale", "settings.display.uiScale"),
        read = { it.uiScale },
        write = { ctx, value -> ctx.actions.setUiScale(value) },
    ),
    toggleEntry(
        "display.autoScreenSize", SettingsCategory.DISPLAY, "Automatically scale image",
        covers = setOf("setAutoScreenSize", "settings.display.autoScreenSize"),
        read = { it.display.autoScreenSize },
        write = { ctx, on -> ctx.actions.setAutoScreenSize(on) },
    ),
    sliderEntry(
        "display.screenSize", "Image scale", DisplaySettings.screenSizes, "display.autoScreenSize",
        covers = setOf("setScreenSize", "settings.display.screenSize"),
        read = { it.screenSize },
        write = { ctx, value -> ctx.actions.setScreenSize(value) },
    ),
)

private fun appearanceEntries(): List<SettingEntry> {
    val accentOptions = enumOptions<AccentColor> { it.label }
    val orderOptions = listOf(Kind.Option(AppOrder.A_TO_Z.name, "A to Z"), Kind.Option(AppOrder.MOST_USED.name, "Most used"))
    return listOf(
        toggleEntry(
            "appearance.lowEffects", SettingsCategory.APPEARANCE, "Low effects",
            subtitle = "Swaps the app art backdrop on Home for a plain gradient, which is smoother on slower hardware",
            covers = setOf("setLowEffects", "settings.lowEffects"),
            read = { it.lowEffects },
            write = { ctx, on -> ctx.actions.setLowEffects(on) },
        ),
        toggleEntry(
            "appearance.recentPortraits", SettingsCategory.APPEARANCE, RECENT_PORTRAITS_TITLE,
            subtitle = RECENT_PORTRAITS_SUBTITLE,
            covers = setOf("setRecentPortraits", "settings.recentPortraits"),
            read = { it.recentPortraits },
            write = { ctx, on -> ctx.actions.setRecentPortraits(on) },
        ),
        toggleEntry(
            "appearance.uiSounds", SettingsCategory.APPEARANCE, "UI sounds",
            covers = setOf("setUiSounds", "settings.uiSounds"),
            read = { it.uiSounds },
            write = { ctx, on -> ctx.actions.setUiSounds(on) },
        ),
        SettingEntry(
            id = "appearance.navigationSounds",
            category = SettingsCategory.APPEARANCE,
            label = "Navigation sounds",
            gate = Gate.AREA,
            scope = Scope.DEVICE,
            kind = Kind.Toggle,
            covers = setOf("setNavigationSounds", "settings.navigationSounds"),
            read = { ctx ->
                ctx.settings.json {
                    buildJsonObject {
                        put("value", it.navigationSounds)
                        put("enabled", it.uiSounds)
                    }
                }
            },
            write = toggleWrite { ctx, on -> ctx.actions.setNavigationSounds(on) },
        ),
        SettingEntry(
            id = "appearance.accent",
            category = SettingsCategory.APPEARANCE,
            label = "Accent color",
            gate = Gate.NONE,
            scope = Scope.PERSON,
            kind = Kind.Choice(accentOptions),
            covers = setOf("profiles.setAccent"),
            read = { ctx ->
                ctx.actions.profiles.profiles.json { people ->
                    val accent = people.firstOrNull { it.id == ctx.person }?.accent
                    accent?.let { JsonPrimitive(it.name) } ?: JsonNull
                }
            },
            write = choiceWrite(accentOptions) { ctx, choice ->
                ctx.actions.profiles.setAccent(ctx.person, AccentColor.valueOf(choice))
            },
        ),
        SettingEntry(
            id = "apps.order",
            category = SettingsCategory.APPEARANCE,
            label = "Apps order",
            gate = Gate.NONE,
            scope = Scope.DEVICE,
            kind = Kind.Choice(orderOptions),
            covers = setOf("setAppsOrder", "settings.appsOrder"),
            read = { ctx -> ctx.settings.json { JsonPrimitive(it.appsOrder.name) } },
            write = choiceWrite(orderOptions) { ctx, choice -> ctx.actions.setAppsOrder(AppOrder.valueOf(choice)) },
        ),
        weatherUnitEntry(),
    )
}

private fun weatherUnitEntry(): SettingEntry {
    val options = listOf(
        Kind.Option(TemperatureUnit.FAHRENHEIT.name, "Fahrenheit"),
        Kind.Option(TemperatureUnit.CELSIUS.name, "Celsius"),
    )
    return SettingEntry(
        id = "weather.unit",
        category = SettingsCategory.INTEGRATIONS,
        label = "Temperature unit",
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.Choice(options),
        covers = setOf("setUnit", "settings.unit"),
        read = { ctx -> ctx.settings.json { JsonPrimitive(it.unit.name) } },
        write = choiceWrite(options) { ctx, choice -> ctx.actions.setUnit(TemperatureUnit.valueOf(choice)) },
    )
}

private fun notificationEntries(): List<SettingEntry> {
    val toasts = toggleEntry(
        "notifications.showToasts", SettingsCategory.NOTIFICATIONS, "Show toasts",
        covers = setOf("notifications.setShowToasts", "settings.showToasts"),
        read = { it.showToasts },
        write = { ctx, on -> ctx.actions.notifications.setShowToasts(on) },
    )
    val families = NoticeFamily.entries.map { family ->
        toggleEntry(
            "notifications.family.${family.name}", SettingsCategory.NOTIFICATIONS, familyRows.toMap().getValue(family),
            covers = setOf("notifications.setFamily", "settings.noticeFamilies"),
            read = { family in it.noticeFamilies },
            write = { ctx, on -> ctx.actions.notifications.setFamily(family, on) },
        )
    }
    return listOf(toasts) + families
}

private fun profileAndAboutEntries(version: String): List<SettingEntry> {
    val rules = enumOptions<PickerRule> { it.label }
    return listOf(
        SettingEntry(
            id = "profiles.pickerRule",
            category = SettingsCategory.PROFILES,
            label = "Show the profile picker",
            gate = Gate.OWNER,
            scope = Scope.DEVICE,
            kind = Kind.Choice(rules),
            covers = setOf("profiles.setPickerRule", "profiles.pickerRule", "settings.pickerRule"),
            read = { ctx -> ctx.settings.json { JsonPrimitive(it.pickerRule.name) } },
            write = choiceWrite(rules) { ctx, choice -> ctx.actions.profiles.setPickerRule(PickerRule.valueOf(choice)) },
        ),
        SettingEntry(
            id = "profiles.locks",
            category = SettingsCategory.PROFILES,
            label = "Locked settings",
            subtitle = "The owner changes these on the TV in Settings, Profiles.",
            gate = Gate.NONE,
            scope = Scope.DEVICE,
            kind = Kind.Info,
            covers = setOf("settings.locks"),
            read = { ctx -> ctx.settings.json { JsonPrimitive(lockedSummary(it.locks.locked)) } },
        ),
        SettingEntry(
            id = "about.version",
            category = SettingsCategory.ABOUT,
            label = "Overwatch",
            gate = Gate.NONE,
            scope = Scope.DEVICE,
            kind = Kind.Info,
            covers = emptySet(),
            read = { flowOf(JsonPrimitive("Version $version")) },
        ),
    )
}

internal fun lockedSummary(locked: Set<SettingsArea>): String =
    if (locked.isEmpty()) "Nothing is locked" else SettingsArea.entries.filter { it in locked }.joinToString(", ") { it.label }

fun simpleEntries(version: String): List<SettingEntry> =
    displayEntries() + appearanceEntries() + notificationEntries() + profileAndAboutEntries(version)
