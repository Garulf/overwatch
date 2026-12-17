package com.garulf.overwatch.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

private val entityId = Regex("[a-z0-9_]+\\.[a-z0-9_]+")
private val brightnessModes = setOf("brightness", "color_temp", "hs", "xy", "rgb", "rgbw", "rgbww", "white")
private val windowCoverings = setOf("awning", "blind", "curtain", "shade", "shutter")
private const val COVER_SET_POSITION = 4
private const val FAN_SET_SPEED = 1

private fun String.kind(): HaKind? = when (substringBefore('.')) {
    "light" -> HaKind.LIGHT
    "switch", "input_boolean" -> HaKind.SWITCH
    "fan" -> HaKind.FAN
    "cover" -> HaKind.COVER
    "scene" -> HaKind.SCENE
    else -> null
}

internal fun JsonObject.asEntity(rooms: HaRegistry): HaEntity? {
    val id = text("entity_id") ?: return null
    val kind = id.kind() ?: return null
    if (id in rooms.excluded || !entityId.matches(id)) return null
    val state = text("state") ?: return null
    val attributes = get("attributes") as? JsonObject ?: return null
    if (kind == HaKind.COVER && attributes.text("device_class") !in windowCoverings) return null
    val available = when (kind) {
        HaKind.SCENE -> state != "unavailable"
        HaKind.COVER -> state == "open" || state == "closed"
        else -> state == "on" || state == "off"
    }
    val on = state == "on" || state == "open"
    val features = attributes.text("supported_features")?.toIntOrNull() ?: 0
    fun number(key: String) = attributes.text(key)?.toDoubleOrNull()?.takeIf { it.isFinite() }
    val fanSpeeds = if (kind == HaKind.FAN) {
        number("percentage_step")?.takeIf { it in 1.0..100.0 }?.let { (100 / it).roundToInt() }
    } else null
    val level = when {
        !available -> null
        kind == HaKind.LIGHT -> {
            val brightness = number("brightness")
            val modes = attributes["supported_color_modes"] as? JsonArray
            val dimmable = modes?.any { (it as? JsonPrimitive)?.content in brightnessModes } == true
            when {
                on && brightness != null -> (brightness * 100 / 255).roundToInt().coerceIn(1, 100)
                !on && dimmable -> 0
                else -> null
            }
        }
        kind == HaKind.FAN && (features and FAN_SET_SPEED) != 0 ->
            if (on) number("percentage")?.roundToInt() else 0
        kind == HaKind.COVER && (features and COVER_SET_POSITION) != 0 ->
            number("current_position")?.roundToInt()
        else -> null
    }
    val name = attributes.text("friendly_name")?.trim()?.ifBlank { null }
        ?: id.substringAfter('.').replace('_', ' ')
    val room = rooms.areas[id]?.trim()?.ifBlank { null } ?: "Other"
    return HaEntity(id, name, room, kind, on, available, level?.coerceIn(0, 100), fanSpeeds)
}

internal fun HaEntity.command(target: Int?): Pair<String, JsonObject> {
    if (!available || !entityId.matches(id) || id.kind() != kind) throw HaFailure("This device is unavailable.")
    if (target != null && (target !in 0..100 || level == null)) throw HaFailure("This level is not supported.")
    val service = when {
        target == null -> when (kind) {
            HaKind.SCENE -> "turn_on"
            HaKind.COVER -> if (on) "close_cover" else "open_cover"
            else -> if (on) "turn_off" else "turn_on"
        }
        kind == HaKind.COVER -> "set_cover_position"
        target == 0 -> "turn_off"
        kind == HaKind.LIGHT -> "turn_on"
        kind == HaKind.FAN -> if (on) "set_percentage" else "turn_on"
        else -> throw HaFailure("This device cannot be adjusted.")
    }
    val data = buildJsonObject {
        put("entity_id", id)
        if (target != null && service != "turn_off") {
            when (kind) {
                HaKind.LIGHT -> put("brightness_pct", target)
                HaKind.FAN -> put("percentage", target)
                HaKind.COVER -> put("position", target)
                else -> Unit
            }
        }
    }
    return "services/${id.substringBefore('.')}/$service" to data
}
