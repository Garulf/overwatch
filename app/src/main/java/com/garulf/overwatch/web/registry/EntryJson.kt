package com.garulf.overwatch.web.registry

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

internal fun JsonElement.asBoolean(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

internal fun JsonElement.asInt(): Int? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

internal fun JsonElement.asText(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.text(key: String): String? = this[key]?.asText()

internal fun JsonObject.int(key: String): Int? = this[key]?.asInt()

internal fun JsonObject.flag(key: String): Boolean? = this[key]?.asBoolean()

internal fun <T> Flow<T>.json(render: (T) -> JsonElement): Flow<JsonElement> = map(render).distinctUntilChanged()

internal fun toggleWrite(apply: suspend (EntryContext, Boolean) -> Unit): suspend (EntryContext, JsonElement) -> WriteResult =
    { ctx, value ->
        val on = value.asBoolean()
        if (on == null) {
            WriteResult.Invalid("Expected true or false.")
        } else {
            apply(ctx, on)
            WriteResult.Ok
        }
    }

internal fun sliderWrite(
    min: Int,
    max: Int,
    step: Int,
    apply: suspend (EntryContext, Int) -> Unit,
): suspend (EntryContext, JsonElement) -> WriteResult = { ctx, value ->
    val number = value.asInt()
    when {
        number == null -> WriteResult.Invalid("Expected a number.")
        number !in min..max || (number - min) % step != 0 -> WriteResult.Invalid("Pick a value from $min to $max in steps of $step.")
        else -> {
            apply(ctx, number)
            WriteResult.Ok
        }
    }
}

internal fun choiceWrite(
    options: List<Kind.Option>,
    apply: suspend (EntryContext, String) -> Unit,
): suspend (EntryContext, JsonElement) -> WriteResult = { ctx, value ->
    val choice = (value as? JsonPrimitive)?.content
    if (choice == null || options.none { it.value == choice }) {
        WriteResult.Invalid("Not one of the listed options.")
    } else {
        apply(ctx, choice)
        WriteResult.Ok
    }
}
