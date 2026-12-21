package com.garulf.overwatch.home.band

import androidx.compose.runtime.compositionLocalOf
import com.garulf.overwatch.shell.MenuItem
import kotlinx.serialization.Serializable

@Serializable
data class PersonalLayout(
    val menu: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val start: String = MenuItem.HOME.name,
    val hideSpoilers: Boolean = false,
    val previews: Boolean = true,
    val shortcuts: Map<String, String> = emptyMap(),
    val movies: MovieView? = null,
) {
    val ordered get() = (menu.mapNotNull { name -> MenuItem.entries.find { it.name == name } } + MenuItem.entries).distinct()
    val visible get() = ordered.filter { it.required || it.name !in hidden }
    val landing get() = visible.firstOrNull { it.name == start && it.canStart } ?: MenuItem.HOME

    fun move(item: MenuItem, delta: Int): PersonalLayout {
        val items = ordered.toMutableList()
        val from = items.indexOf(item)
        if (from + delta !in items.indices) return this
        items.add(from + delta, items.removeAt(from))
        return copy(menu = items.map { it.name })
    }
}

internal val MenuItem.required get() = this == MenuItem.HOME || this == MenuItem.SETTINGS || this == MenuItem.POWER
internal val MenuItem.canStart get() = this != MenuItem.SETTINGS && this != MenuItem.POWER

internal val LocalLayout = compositionLocalOf { PersonalLayout() }
