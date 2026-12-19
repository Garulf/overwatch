package com.garulf.overwatch.ha

import kotlin.math.roundToInt

internal enum class HaKind { LIGHT, SWITCH, FAN, COVER, SCENE }

internal data class HaEntity(
    val id: String,
    val name: String,
    val room: String,
    val kind: HaKind,
    val on: Boolean = false,
    val available: Boolean = true,
    val level: Int? = null,
    val fanSpeeds: Int? = null,
) {
    fun adjacentLevel(current: Int, direction: Int): Int {
        val speeds = fanSpeeds ?: return (current + direction * 5).coerceIn(0, 100)
        val position = (current * speeds / 100f).roundToInt()
        return (position + direction).coerceIn(0, speeds) * 100 / speeds
    }
}

internal interface HaClient {
    val address: String
    suspend fun load(): List<HaEntity>
    suspend fun execute(entity: HaEntity, level: Int? = null)
}

internal class HaFailure(val reason: String) : Exception(reason)

internal data class HaRoom(val name: String, val entities: List<HaEntity>)

internal data class SceneShortcut(val key: String, val label: String, val available: Boolean)

internal data class HaPanelState(
    val favorites: List<HaEntity> = emptyList(),
    val scenes: List<HaEntity> = emptyList(),
    val rooms: List<HaRoom> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val pending: String? = null,
    val message: String? = null,
) {
    val entities get() = favorites + scenes + rooms.flatMap { it.entities }
    val availableScenes get() = entities.filter { it.kind == HaKind.SCENE && it.available }
}

internal fun List<HaEntity>.byRoom(): List<HaRoom> = groupBy { it.room }
    .map { (name, items) ->
        HaRoom(name, items.sortedWith(compareBy<HaEntity> { it.kind == HaKind.SCENE }.thenBy { it.name.lowercase() }.thenBy { it.id }))
    }
    .sortedBy { it.name.lowercase() }

internal fun homePanel(entities: List<HaEntity>, pins: List<String>): HaPanelState {
    val remaining = entities.associateByTo(linkedMapOf()) { it.id }
    val (scenes, devices) = pins.mapNotNull(remaining::remove).partition { it.kind == HaKind.SCENE }
    return HaPanelState(favorites = devices, scenes = scenes, rooms = remaining.values.toList().byRoom())
}
