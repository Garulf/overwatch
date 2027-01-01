package com.garulf.overwatch.home.band

import androidx.compose.runtime.compositionLocalOf
import com.garulf.overwatch.shell.MenuItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class PersonalLayout(
    val menu: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val start: String = MenuItem.HOME.name,
    val hideSpoilers: Boolean = false,
    val previews: Boolean = true,
    val shortcuts: Map<String, String> = emptyMap(),
    val movies: MovieView? = null,
    val themes: Boolean = true,
    val themedCollections: Boolean = true,
    @Transient val cameras: Boolean = false,
    @Transient val music: Boolean = false,
    @Transient val liveTv: Boolean = false,
) {
    val ordered get() = arranged().filter {
        when (it) {
            MenuItem.CAMERAS -> cameras
            MenuItem.MUSIC -> music
            MenuItem.LIVE_TV -> liveTv
            else -> true
        }
    }
    val visible get() = ordered.filter { it.required || it.name !in hidden }
    val landing get() = visible.firstOrNull { it.name == start && it.canStart } ?: MenuItem.HOME

    private fun arranged(): MutableList<MenuItem> {
        val items = menu.mapNotNull { name -> MenuItem.entries.find { it.name == name } }.distinct().toMutableList()
        MenuItem.entries.forEachIndexed { index, item ->
            if (item !in items) items.add(if (index == 0) 0 else items.indexOf(MenuItem.entries[index - 1]) + 1, item)
        }
        return items
    }

    fun move(item: MenuItem, delta: Int): PersonalLayout {
        val from = ordered.indexOf(item)
        val target = ordered.getOrNull(from + delta)
        if (from < 0 || target == null) return this
        val items = arranged()
        items.remove(item)
        items.add(items.indexOf(target) + if (delta > 0) 1 else 0, item)
        return copy(menu = items.map { it.name })
    }
}

internal val MenuItem.required get() = this == MenuItem.HOME || this == MenuItem.SETTINGS || this == MenuItem.POWER
internal val MenuItem.canStart
    get() = this !in setOf(MenuItem.SETTINGS, MenuItem.POWER, MenuItem.CAMERAS, MenuItem.MUSIC, MenuItem.LIVE_TV)

internal val LocalLayout = compositionLocalOf { PersonalLayout() }
