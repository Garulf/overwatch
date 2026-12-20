package com.garulf.overwatch.web

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.search.*
import com.garulf.overwatch.web.registry.text
import kotlinx.serialization.json.*

internal class PhoneRemote(
    private val profile: ProfileId,
    private val active: () -> Boolean,
    private val blocked: () -> Boolean,
    private val field: () -> ((String) -> Unit)?,
    private val search: suspend (String) -> List<SearchResult>,
    private val open: (SearchResult) -> Unit,
) {
    suspend fun handle(body: JsonObject): JsonObject? {
        if (!active() || body.text("person") != profile.value) return null
        val text = body.text("text")?.takeIf { it.length <= 256 && it.none(Char::isISOControl) } ?: return null
        val action = body.text("action")
        if (action == "type") {
            val input = field() ?: return null
            input(text)
            return buildJsonObject { put("sent", true) }
        }
        if (blocked() || text.isBlank() || action !in listOf("search", "open")) return null
        val matches = search(text)
        if (!active() || blocked()) return null
        if (action == "open") {
            val result = matches.singleOrNull { it.key == body.text("key") } ?: return null
            open(result)
            return buildJsonObject { put("sent", true) }
        }
        return buildJsonObject {
            putJsonArray("results") {
                for (result in matches) addJsonObject {
                    put("key", result.key)
                    put("title", result.title)
                    put("kind", result.kind.name)
                }
            }
        }
    }
}
