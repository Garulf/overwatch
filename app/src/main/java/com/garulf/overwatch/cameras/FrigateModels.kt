package com.garulf.overwatch.cameras

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

internal data class LiveStream(val label: String, val name: String)

internal data class Camera(
    val id: String,
    val name: String,
    val off: Boolean = false,
    val detecting: Boolean = true,
    val clips: Boolean = true,
    val streams: List<LiveStream> = listOf(LiveStream(id, id)),
) {
    fun overview(chosen: String?): LiveStream =
        streams.firstOrNull { it.name == chosen }
            ?: streams.firstOrNull { SMALL_STREAM in it.label || SMALL_STREAM in it.name }
            ?: streams.last()

    fun fullScreen(chosen: String?): LiveStream {
        val small = overview(chosen)
        return streams.firstOrNull { it != small } ?: small
    }
}

internal data class Clip(
    val id: String,
    val camera: String,
    val start: Double,
    val end: Double?,
    val alert: Boolean,
    val thumb: String?,
    val objects: List<String>,
)

private val SMALL_STREAM = Regex("(?<![a-z0-9])(sub|low|sd)(?![a-z0-9])", RegexOption.IGNORE_CASE)
private const val MEDIA_ROOT = "/media/frigate"

internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
internal fun JsonElement?.value(key: String): JsonPrimitive? = (this as? JsonObject)?.get(key) as? JsonPrimitive
internal fun JsonElement?.strings(key: String): List<String>? =
    ((this as? JsonObject)?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

internal fun parseCameras(config: JsonObject, allowed: Set<String>?): List<Camera> =
    config.obj("cameras").orEmpty().entries
        .filter { (id, camera) -> (allowed == null || id in allowed) && camera.isShown() }
        .sortedBy { (_, camera) -> camera.obj("ui").value("order")?.intOrNull ?: 0 }
        .map { (id, camera) ->
            Camera(
                id = id,
                name = camera.value("friendly_name")?.contentOrNull?.takeIf { it.isNotBlank() } ?: readableName(id),
                off = camera.value("enabled")?.booleanOrNull == false,
                detecting = camera.obj("detect").value("enabled")?.booleanOrNull != false,
                clips = camera.obj("ui").value("review")?.booleanOrNull != false,
                streams = camera.obj("live").obj("streams").orEmpty().mapNotNull { (label, name) ->
                    (name as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { LiveStream(label, it) }
                }.ifEmpty { listOf(LiveStream(id, id)) },
            )
        }

private fun JsonElement.isShown(): Boolean {
    val enabled = value("enabled")?.booleanOrNull != false
    val onlyPaused = value("enabled_in_config")?.booleanOrNull == true
    return (enabled || onlyPaused) && obj("ui").value("dashboard")?.booleanOrNull != false
}

private fun readableName(id: String) =
    id.split('_').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

internal fun parseClips(json: JsonArray): List<Clip> = json.mapNotNull { item ->
    Clip(
        id = item.value("id")?.contentOrNull ?: return@mapNotNull null,
        camera = item.value("camera")?.contentOrNull ?: return@mapNotNull null,
        start = item.value("start_time")?.doubleOrNull ?: return@mapNotNull null,
        end = item.value("end_time")?.doubleOrNull,
        alert = item.value("severity")?.contentOrNull == "alert",
        thumb = item.value("thumb_path")?.contentOrNull?.takeIf { it.startsWith("$MEDIA_ROOT/clips/") }
            ?.removePrefix(MEDIA_ROOT),
        objects = item.obj("data").strings("objects").orEmpty().map { it.removeSuffix("-verified") }.distinct(),
    )
}.sortedByDescending { it.start }
