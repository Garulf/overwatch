package com.garulf.overwatch.ha

internal enum class HaKind { LIGHT, SWITCH, FAN, COVER, SCENE }

internal data class HaEntity(
    val id: String,
    val name: String,
    val room: String,
    val kind: HaKind,
    val on: Boolean = false,
    val available: Boolean = true,
    val level: Int? = null,
    val step: Int = 5,
)

internal interface HaClient {
    val address: String
    suspend fun load(): List<HaEntity>
    suspend fun execute(entity: HaEntity, level: Int? = null)
}

internal class HaFailure(val reason: String) : Exception(reason)

internal data class HaRoom(val name: String, val entities: List<HaEntity>)

internal data class HaPanelState(
    val favorites: List<HaEntity> = emptyList(),
    val scenes: List<HaEntity> = emptyList(),
    val rooms: List<HaRoom> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val pending: String? = null,
    val message: String? = null,
)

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
