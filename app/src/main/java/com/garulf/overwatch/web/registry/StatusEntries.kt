package com.garulf.overwatch.web.registry

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.settings.ui.DOORBELL_ADDRESS_ERROR
import com.garulf.overwatch.settings.ui.DOORBELL_TITLE
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.IndicatorOptions
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.Visibility
import com.garulf.overwatch.status.validCamera
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val UNAVAILABLE = "The status bar is not available on this TV."

private typealias ActionBody = suspend (EntryContext, JsonObject) -> ActionResult

private fun statusFlow(ctx: EntryContext, read: (StatusControls) -> Flow<JsonElement>): Flow<JsonElement> =
    ctx.status?.let(read) ?: flowOf(JsonNull)

private fun statusEntry(
    id: String,
    label: String,
    kind: Kind,
    covers: Set<String>,
    subtitle: String? = null,
    read: (StatusControls) -> Flow<JsonElement>,
    write: (suspend (EntryContext, JsonElement) -> WriteResult)? = null,
    actions: Map<String, ActionBody> = emptyMap(),
) = SettingEntry(
    id = id,
    category = SettingsCategory.DISPLAY,
    label = label,
    subtitle = subtitle,
    gate = Gate.AREA,
    scope = Scope.DEVICE,
    kind = kind,
    covers = covers,
    read = { ctx -> statusFlow(ctx, read) },
    write = write,
    actions = actions,
)

private fun statusAction(body: suspend (StatusControls, JsonObject) -> ActionResult): ActionBody = { ctx, args ->
    ctx.status?.let { body(it, args) } ?: ActionResult.Invalid(UNAVAILABLE)
}

private fun statusWrite(body: suspend (StatusControls, JsonElement) -> WriteResult): suspend (EntryContext, JsonElement) -> WriteResult =
    { ctx, value -> ctx.status?.let { body(it, value) } ?: WriteResult.Invalid(UNAVAILABLE) }

private fun toggleStatusEntry(
    id: String,
    label: String,
    subtitle: String?,
    covers: Set<String>,
    read: (StatusSettings) -> Boolean,
    apply: (StatusSettings, Boolean) -> StatusSettings,
) = statusEntry(
    id, label, Kind.Toggle, covers, subtitle,
    read = { status -> status.settings.json { JsonPrimitive(read(it)) } },
    write = statusWrite { status, value ->
        val on = value.asBoolean()
        if (on == null) {
            WriteResult.Invalid("Expected true or false.")
        } else {
            status.edit { apply(it, on) }
            WriteResult.Ok
        }
    },
)

private fun <T> movedTo(items: List<T>, item: T, to: Int): List<T> =
    items.toMutableList().apply { add(to, removeAt(indexOf(item))) }

private fun orderMove(
    ids: suspend (StatusControls) -> List<String>,
    apply: (StatusSettings, List<String>) -> StatusSettings,
): ActionBody = statusAction { status, args ->
    val current = ids(status)
    val id = args.text("id")
    val to = args.int("to")
    when {
        id == null || id !in current -> ActionResult.Invalid("Unknown item.")
        to == null || to !in current.indices -> ActionResult.Invalid("Position is out of range.")
        else -> {
            val order = movedTo(current, id, to)
            status.edit { apply(it, order) }
            ActionResult.Ok()
        }
    }
}

private fun orderedIndicators(settings: StatusSettings, items: List<Indicator>) = settings.ordered(items)

private fun visibilityRows(settings: StatusSettings): JsonArray = buildJsonArray {
    for (item in settings.systemItems) {
        add(
            buildJsonObject {
                put("item", item.name)
                put("label", item.label)
                put("mode", (settings.visibility[item] ?: Visibility.AUTO).name)
                put(
                    "modes",
                    buildJsonArray {
                        Visibility.entries.forEach { mode ->
                            add(buildJsonObject {
                                put("value", mode.name)
                                put("label", mode.label)
                            })
                        }
                    },
                )
            },
        )
    }
}

private fun systemOrderRows(settings: StatusSettings): JsonArray = buildJsonArray {
    for (item in settings.systemItems) {
        add(buildJsonObject {
            put("id", item.name)
            put("label", item.label)
        })
    }
}

private fun indicatorOrderRows(settings: StatusSettings, items: List<Indicator>): JsonArray = buildJsonArray {
    for (item in orderedIndicators(settings, items)) {
        add(buildJsonObject {
            put("id", item.id)
            put("label", item.title)
        })
    }
}

private fun indicatorRows(settings: StatusSettings, items: List<Indicator>): JsonArray = buildJsonArray {
    for (source in orderedIndicators(settings, items)) {
        val item = source.configured(settings.overrides[source.id])
        add(
            buildJsonObject {
                put("id", item.id)
                put("title", item.title)
                put("hideOnMedia", item.hideOnMedia)
                put("showChanges", item.showChanges)
                put("showTitle", item.showTitle)
            },
        )
    }
}

private fun excludedRows(settings: StatusSettings, apps: List<Pair<String, String>>): JsonArray = buildJsonArray {
    val labels = apps.toMap()
    for (pkg in labels.keys + settings.excluded) {
        add(
            buildJsonObject {
                put("package", pkg)
                put("label", labels[pkg] ?: pkg)
                put("hidden", pkg in settings.excluded)
            },
        )
    }
}

private val indicatorFields = mapOf<String, (IndicatorOptions, Boolean) -> IndicatorOptions>(
    "hideOnMedia" to { options, on -> options.copy(hideOnMedia = on) },
    "showChanges" to { options, on -> options.copy(showChanges = on) },
    "showTitle" to { options, on -> options.copy(showTitle = on) },
)

private val setIndicatorField = statusAction { status, args ->
    val id = args.text("id")
    val change = args.text("field")?.let(indicatorFields::get)
    val on = args["value"]?.asBoolean()
    when {
        id == null || status.indicators.first().none { it.id == id } -> ActionResult.Invalid("Unknown indicator.")
        change == null -> ActionResult.Invalid("Unknown field.")
        on == null -> ActionResult.Invalid("Expected true or false.")
        else -> {
            status.edit {
                val options = change(it.overrides[id] ?: IndicatorOptions(), on)
                it.copy(overrides = it.overrides + (id to options))
            }
            ActionResult.Ok()
        }
    }
}

private val resetIndicator = statusAction { status, args ->
    val id = args.text("id")
    if (id == null) {
        ActionResult.Invalid("Unknown indicator.")
    } else {
        status.edit { it.copy(overrides = it.overrides - id) }
        ActionResult.Ok()
    }
}

private val setVisibility = statusAction { status, args ->
    val item = SystemItem.entries.firstOrNull { it.name == args.text("item") }
    val mode = Visibility.entries.firstOrNull { it.name == args.text("mode") }
    when {
        item == null -> ActionResult.Invalid("Unknown item.")
        mode == null -> ActionResult.Invalid("Unknown mode.")
        else -> {
            status.edit { it.copy(visibility = it.visibility + (item to mode)) }
            ActionResult.Ok()
        }
    }
}

private val setExcluded = statusAction { status, args ->
    val pkg = args.text("package")?.takeIf { it.isNotBlank() }
    val hidden = args.flag("hidden")
    when {
        pkg == null -> ActionResult.Invalid("Unknown app.")
        hidden == null -> ActionResult.Invalid("Expected true or false.")
        else -> {
            status.edit { it.copy(excluded = if (hidden) it.excluded + pkg else it.excluded - pkg) }
            ActionResult.Ok()
        }
    }
}

private fun accessEntry(
    id: String,
    label: String,
    subtitle: String?,
    openOnTv: OpenOnTv,
    intent: () -> Intent,
    granted: (StatusControls) -> Flow<Boolean>,
) = statusEntry(
    id, label, Kind.OnTv, covers = emptySet(), subtitle = subtitle,
    read = { status -> granted(status).json { buildJsonObject { put("granted", it) } } },
    actions = mapOf("open" to openAction(openOnTv, intent)),
)

private fun overlayIntent() = Intent(
    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
    Uri.parse("package:${BuildConfig.APPLICATION_ID}"),
)

private fun secondsEntry(): SettingEntry {
    val options = StatusSettings.durations.map { Kind.Option(it.toString(), "$it seconds") }
    return statusEntry(
        "statusBar.seconds", "Show changes for", Kind.Choice(options), setOf("settings.statusBar.seconds"),
        read = { status -> status.settings.json { JsonPrimitive(it.seconds.toString()) } },
        write = statusWrite { status, value ->
            val seconds = (value as? JsonPrimitive)?.content?.toIntOrNull()
            if (seconds == null || seconds !in StatusSettings.durations) {
                WriteResult.Invalid("Not one of the listed durations.")
            } else {
                status.edit { it.copy(seconds = seconds) }
                WriteResult.Ok
            }
        },
    )
}

private fun opacityEntry() = statusEntry(
    "statusBar.opacity", "Background opacity", Kind.Slider(0, 100, 1, null), setOf("settings.statusBar.opacity"),
    read = { status -> status.settings.json { JsonPrimitive(it.opacity) } },
    write = statusWrite { status, value ->
        val opacity = value.asInt()
        if (opacity == null || opacity !in 0..100) {
            WriteResult.Invalid("Pick a value from 0 to 100.")
        } else {
            status.edit { it.copy(opacity = opacity) }
            WriteResult.Ok
        }
    },
)

private fun listEntries(): List<SettingEntry> = listOf(
    statusEntry(
        "statusBar.visibility", "Overwatch", Kind.ListOf(listOf("set")), setOf("settings.statusBar.visibility"),
        read = { status -> status.settings.json(::visibilityRows) },
        actions = mapOf("set" to setVisibility),
    ),
    statusEntry(
        "statusBar.systemOrder", "Overwatch order", Kind.ListOf(listOf("move")), setOf("settings.statusBar.systemOrder"),
        read = { status -> status.settings.json(::systemOrderRows) },
        actions = mapOf(
            "move" to orderMove(
                ids = { status -> status.settings.first().systemItems.map { it.name } },
                apply = { settings, order -> settings.copy(systemOrder = order.map(SystemItem::valueOf)) },
            ),
        ),
    ),
    statusEntry(
        "statusBar.indicatorOrder", "Indicator order", Kind.ListOf(listOf("move")), setOf("settings.statusBar.indicatorOrder"),
        read = { status -> combine(status.settings, status.indicators, ::indicatorOrderRows).json { it } },
        actions = mapOf(
            "move" to orderMove(
                ids = { status -> orderedIndicators(status.settings.first(), status.indicators.first()).map { it.id } },
                apply = { settings, order -> settings.copy(indicatorOrder = order) },
            ),
        ),
    ),
    statusEntry(
        "statusBar.indicators", "Home Assistant", Kind.ListOf(listOf("set", "reset")), setOf("settings.statusBar.overrides"),
        read = { status -> combine(status.settings, status.indicators, ::indicatorRows).json { it } },
        actions = mapOf("set" to setIndicatorField, "reset" to resetIndicator),
    ),
    statusEntry(
        "statusBar.excluded", "Hide in apps", Kind.ListOf(listOf("set")), setOf("settings.statusBar.excluded"),
        subtitle = "Hide everything, including changes and always-visible items.",
        read = { status -> combine(status.settings, status.launchableApps, ::excludedRows).json { it } },
        actions = mapOf("set" to setExcluded),
    ),
)

private fun doorbellEntry() = SettingEntry(
    id = "notifications.doorbellCamera",
    category = SettingsCategory.NOTIFICATIONS,
    label = DOORBELL_TITLE,
    subtitle = "HTTP or HTTPS address of a live HLS feed. Doorbell notifications show it muted for 15 seconds.",
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.Secret,
    covers = emptySet(),
    read = { ctx ->
        statusFlow(ctx) { status -> status.doorbellCameraSet.json { buildJsonObject { put("set", it) } } }
    },
    write = statusWrite { status, value ->
        val url = value.asText()?.trim()
        if (url.isNullOrEmpty() || !validCamera(url)) {
            WriteResult.Invalid(DOORBELL_ADDRESS_ERROR)
        } else {
            status.setDoorbellCamera(url)
            WriteResult.Ok
        }
    },
    actions = mapOf(
        "clear" to statusAction { status, _ ->
            status.setDoorbellCamera("")
            ActionResult.Ok()
        },
    ),
)

fun statusEntries(openOnTv: OpenOnTv): List<SettingEntry> = listOf(
    toggleStatusEntry(
        "statusBar.enabled", "Show over other apps", "Hide temporarily from Quick Access.",
        covers = setOf("settings.statusBar.enabled"),
        read = { it.enabled },
        apply = { settings, on -> settings.copy(enabled = on) },
    ),
    opacityEntry(),
    secondsEntry(),
) + listEntries() + listOf(
    accessEntry("statusBar.overlayAccess", "Display over other apps", null, openOnTv, ::overlayIntent) { it.overlayGranted },
    accessEntry(
        "statusBar.usageAccess", "Usage access", "Detect games and excluded apps.", openOnTv,
        { Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
    ) { it.usageGranted },
    doorbellEntry(),
)
