package com.garulf.overwatch.status

import kotlinx.serialization.Serializable

enum class Visibility(val label: String) {
    AUTO("Hide during media and games"),
    ALWAYS("Always show"),
    NEVER("Never show"),
}

enum class SystemItem(val label: String) {
    MUSIC("Now playing"), SYNC("Sync"), SEARCH("Search"), REMOTE("Remote"), UPDATE("Update"), NOTIFICATIONS("Notifications"), NETWORK("Network"),
    WEATHER("Weather"), CLOCK("Clock"), PROFILE("Profile"),
}

internal fun withNewItems(saved: List<SystemItem>): List<SystemItem> {
    val order = saved.distinct().toMutableList()
    SystemItem.entries.forEachIndexed { index, item ->
        if (item in order) return@forEachIndexed
        val before = SystemItem.entries.take(index).lastOrNull { it in order }
        order.add(before?.let { order.indexOf(it) + 1 } ?: 0, item)
    }
    return order
}

@Serializable
data class IndicatorOptions(
    val hideOnMedia: Boolean? = null,
    val showChanges: Boolean? = null,
    val showTitle: Boolean? = null,
)

@Serializable
data class StatusSettings(
    val enabled: Boolean = false,
    val opacity: Int = 36,
    val seconds: Int = 5,
    val excluded: Set<String> = emptySet(),
    val visibility: Map<SystemItem, Visibility> = emptyMap(),
    val systemOrder: List<SystemItem> = emptyList(),
    val indicatorOrder: List<String> = emptyList(),
    val overrides: Map<String, IndicatorOptions> = emptyMap(),
) {
    val systemItems get() = withNewItems(systemOrder)

    fun normalized() = copy(
        opacity = opacity.coerceIn(0, 100),
        seconds = seconds.takeIf { it in durations } ?: 5,
        systemOrder = systemOrder.distinct(),
        indicatorOrder = indicatorOrder.distinct(),
    )

    fun ordered(items: List<Indicator>) = items.sortedBy {
        indicatorOrder.indexOf(it.id).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
    }

    companion object {
        val durations = listOf(3, 5, 10, 15)
    }
}

data class Indicator(
    val id: String,
    val title: String,
    val icon: String,
    val color: Int,
    val state: String,
    val hideOnMedia: Boolean = true,
    val showChanges: Boolean = true,
    val showTitle: Boolean = true,
) {
    fun configured(options: IndicatorOptions?) = copy(
        hideOnMedia = options?.hideOnMedia ?: hideOnMedia,
        showChanges = options?.showChanges ?: showChanges,
        showTitle = options?.showTitle ?: showTitle,
    )
}

data class Scene(
    val foreground: String? = null,
    val playing: Boolean = false,
    val game: Boolean = false,
    val blocked: Boolean = false,
    val otherMedia: Boolean = false,
    val hasTrack: Boolean = false,
    val syncing: Boolean = false,
)

data class VisibleItems(
    val indicators: Set<String> = emptySet(),
    val system: Set<SystemItem> = emptySet(),
) {
    val empty get() = indicators.isEmpty() && system.isEmpty()

    companion object {
        fun everything(items: List<Indicator>) = VisibleItems(items.mapTo(mutableSetOf()) { it.id }, SystemItem.entries.toSet())
    }
}

class StatusPolicy {
    private var previous = emptyMap<String, Indicator>()
    private val deadlines = mutableMapOf<String, Long>()

    fun nextExpiry(now: Long): Long? = deadlines.values.filter { it > now }.minOrNull()

    fun evaluate(
        settings: StatusSettings,
        scene: Scene,
        items: List<Indicator>,
        now: Long,
    ): VisibleItems {
        val blocked = !settings.enabled || scene.blocked || scene.foreground in settings.excluded
        val quiet = scene.playing || scene.game
        val current = items.associateBy { it.id }
        deadlines.keys.retainAll(current.keys)
        if (blocked || !quiet) deadlines.clear()
        val visible = mutableSetOf<String>()
        for (item in items) {
            val id = item.id
            val configured = item.configured(settings.overrides[id])
            val old = previous[id]
            if (blocked) continue
            if (!quiet || !configured.hideOnMedia) {
                deadlines.remove(id)
                visible.add(id)
            } else if (configured.showChanges) {
                if (old != null && (old.state != item.state || old.icon != item.icon || old.color != item.color)) {
                    deadlines[id] = now + settings.seconds * 1000L
                }
                if ((deadlines[id] ?: 0L) > now) visible.add(id)
            } else {
                deadlines.remove(id)
            }
        }
        previous = current
        if (blocked) return VisibleItems()
        val system = SystemItem.entries.filterTo(mutableSetOf()) {
            if (it == SystemItem.MUSIC && !scene.hasTrack) return@filterTo false
            if (it == SystemItem.SYNC && !scene.syncing) return@filterTo false
            when (settings.visibility[it] ?: Visibility.AUTO) {
                Visibility.ALWAYS -> true
                Visibility.AUTO -> !quiet
                Visibility.NEVER -> false
            }
        }
        return VisibleItems(visible, system)
    }
}
