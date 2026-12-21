package com.garulf.overwatch.web

import com.garulf.overwatch.http.LocalHttpServer.Response
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.web.pairing.PairedPhone
import com.garulf.overwatch.web.registry.Kind
import com.garulf.overwatch.web.registry.SettingEntry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val JSON_TYPE = "application/json; charset=utf-8"

internal class StateView(
    val revision: Long,
    val tvName: String,
    val active: ProfileId,
    val editingFor: ProfileId,
    val people: List<Profile>,
    val unlocked: Boolean,
    val entries: List<SettingEntry>,
    val values: Map<String, JsonElement>,
    val readOnly: (SettingEntry) -> Boolean,
    val lockedAreas: Set<SettingsArea> = emptySet(),
)

internal fun jsonResponse(status: Int, body: JsonElement, headers: Map<String, String> = emptyMap()) =
    Response(status, body.toString(), JSON_TYPE, headers)

internal fun errorResponse(status: Int, message: String) =
    jsonResponse(status, buildJsonObject { put("error", message) })

internal fun stateJson(view: StateView): JsonObject = buildJsonObject {
    put("revision", view.revision)
    put("tv", view.tvName)
    put("active", view.active.value)
    put("editingFor", view.editingFor.value)
    putJsonArray("people") {
        view.people.forEach { person -> add(buildJsonObject { put("id", person.id.value); put("name", person.name) }) }
    }
    put("unlocked", view.unlocked)
    put("ownerHasPin", view.people.any { it.id.isOwner && it.hasPin })
    put("categories", categoriesJson(view))
}

private fun categoriesJson(view: StateView): JsonArray = buildJsonArray {
    val byCategory = view.entries.groupBy { it.category }
    SettingsCategory.entries.forEach { category ->
        val entries = byCategory[category] ?: return@forEach
        add(
            buildJsonObject {
                put("id", category.name.lowercase())
                put("label", category.label)
                put("gated", category.area?.let { it in view.lockedAreas } == true)
                put(
                    "entries",
                    buildJsonArray {
                        entries.forEach { add(entryJson(it, view.values[it.id] ?: JsonNull, view.readOnly(it))) }
                    },
                )
            },
        )
    }
}

internal fun entryJson(entry: SettingEntry, value: JsonElement, readOnly: Boolean): JsonObject = buildJsonObject {
    put("id", entry.id)
    put("label", entry.label)
    put("subtitle", entry.subtitle)
    put("kind", entry.kind.type)
    putKindFields(entry.kind)
    put("gate", entry.gate.name.lowercase())
    put("scope", entry.scope.name.lowercase())
    put("writable", entry.write != null)
    putJsonArray("actions") { entry.actions.keys.forEach { add(JsonPrimitive(it)) } }
    put("value", value)
    put("readOnly", readOnly)
}

private fun JsonObjectBuilder.putKindFields(kind: Kind) {
    when (kind) {
        is Kind.Choice -> putJsonArray("options") {
            kind.options.forEach { add(buildJsonObject { put("value", it.value); put("label", it.label) }) }
        }
        is Kind.Slider -> {
            put("min", kind.min)
            put("max", kind.max)
            put("step", kind.step)
            put("autoId", kind.autoId)
        }
        is Kind.Text -> put("placeholder", kind.placeholder)
        is Kind.ListOf -> putJsonArray("itemActions") { kind.itemActions.forEach { add(JsonPrimitive(it)) } }
        Kind.Toggle, Kind.Secret, Kind.Flow, Kind.OnTv, Kind.Info -> Unit
    }
}

internal fun eventJson(
    revision: Long,
    values: Map<String, JsonElement>,
    tvs: List<LinkedTv>,
    active: ProfileId,
): String = buildJsonObject {
    put("revision", revision)
    put("active", active.value)
    putJsonArray("tvs") {
        for (tv in tvs) add(buildJsonObject {
            put("name", tv.name)
            put("url", tv.address?.url)
        })
    }
    put("values", JsonObject(values))
}.toString()

internal fun changedValues(sent: Map<String, JsonElement>?, current: Map<String, JsonElement>): Map<String, JsonElement> =
    if (sent == null) current else current.filter { (id, value) -> sent[id] != value }

internal fun phonesJson(phones: List<PairedPhone>, caller: PairedPhone): JsonArray = buildJsonArray {
    phones.forEach { phone ->
        add(
            buildJsonObject {
                put("id", phone.id)
                put("name", phone.name)
                put("pairedAt", phone.pairedAt)
                put("lastSeen", phone.lastSeen)
                put("current", phone.id == caller.id)
            },
        )
    }
}

internal fun pairedJson(phone: PairedPhone): JsonObject = buildJsonObject {
    put("id", phone.id)
    put("name", phone.name)
}

internal fun downloadResponse(text: String, fileName: String): Response {
    val safeName = fileName.replace(Regex("""["\\\r\n]"""), "_")
    return Response(200, text, JSON_TYPE, mapOf("Content-Disposition" to "attachment; filename=\"$safeName\""))
}
