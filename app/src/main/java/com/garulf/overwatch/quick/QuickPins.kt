package com.garulf.overwatch.quick

import android.content.SharedPreferences
import com.garulf.overwatch.ha.SceneChoices

private const val ORDER = "pins"
internal const val SCENE_PREFIX = "scene:"
internal const val VOLUME_LABEL = "Volume"

internal class QuickPinStore(private val preferences: SharedPreferences) {
    fun read(): List<String> = preferences.getString(ORDER, null).orEmpty()
        .split(',').filter(String::isNotBlank).distinct()

    fun save(order: List<String>) {
        preferences.edit().putString(ORDER, order.distinct().joinToString(",")).apply()
    }
}

internal class QuickPins(
    val order: List<String> = emptyList(),
    val save: (List<String>) -> Unit = {},
    val canChooseScenes: Boolean = true,
    val runScene: (String) -> Unit = {},
)

internal val QuickItem.pinId: String?
    get() = when (this) {
        is QuickItem.Device -> null
        is QuickItem.Volume -> "volume"
        is QuickItem.Toggle -> toggle.name
        is QuickItem.System -> link.name
        is QuickItem.DeviceSettings -> SystemLink.ACCESSORIES.name
        QuickItem.LauncherSettings -> "launcher"
    }

internal val QuickItem.label: String
    get() = when (this) {
        is QuickItem.Device -> device.name
        is QuickItem.Volume -> VOLUME_LABEL
        is QuickItem.Toggle -> toggle.label
        is QuickItem.System -> link.label
        is QuickItem.DeviceSettings -> "Device settings"
        QuickItem.LauncherSettings -> LAUNCHER_SETTINGS_LABEL
    }

internal class QuickControls(groups: List<QuickGroup>, order: List<String>, choices: SceneChoices) {
    val items = groups.flatMap { it.items }.mapNotNull { item -> item.pinId?.let { it to item } }.toMap()
    val scenes = choices.scenes.associateBy { SCENE_PREFIX + it.key }
    val available = items.filterValues { item ->
        when (item) {
            is QuickItem.System -> !item.locked
            is QuickItem.Toggle -> !item.locked
            is QuickItem.DeviceSettings -> !item.locked
            else -> true
        }
    }.keys - order.toSet()
    val remaining = groups.mapNotNull { group ->
        val rows = group.items.filterNot { it.pinId in order }
        if (rows.isEmpty()) null else QuickGroup(group.header, rows)
    }

    fun label(id: String): String = items[id]?.label ?: scenes[id]?.label
        ?: SystemLink.entries.find { it.name == id }?.label
        ?: QuickToggle.entries.find { it.name == id }?.label
        ?: when {
            id.startsWith(SCENE_PREFIX) -> "Home Assistant scene"
            id == "volume" -> VOLUME_LABEL
            else -> "Unknown control"
        }
}

internal fun List<String>.movePin(id: String, offset: Int): List<String> {
    val index = indexOf(id)
    if (index < 0 || index + offset !in indices) return this
    return toMutableList().apply {
        removeAt(index)
        add(index + offset, id)
    }
}
