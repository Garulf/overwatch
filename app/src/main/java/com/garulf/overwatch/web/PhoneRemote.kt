package com.garulf.overwatch.web

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.search.*
import com.garulf.overwatch.web.registry.text
import kotlinx.serialization.json.*

internal val phoneButtons = setOf(
    RemoteAction.UP, RemoteAction.DOWN, RemoteAction.LEFT, RemoteAction.RIGHT, RemoteAction.OK,
    RemoteAction.BACK, RemoteAction.HOME, RemoteAction.MENU, RemoteAction.QUICK,
    RemoteAction.PLAY_PAUSE, RemoteAction.PREVIOUS, RemoteAction.NEXT,
    RemoteAction.VOLUME_DOWN, RemoteAction.MUTE, RemoteAction.VOLUME_UP,
)

internal fun phoneButton(name: String?): RemoteAction? = phoneButtons.firstOrNull { it.name == name }

internal class PhoneRemote(
    private val profile: ProfileId,
    private val active: () -> Boolean,
    private val blocked: () -> Boolean,
    private val field: () -> ((String) -> Unit)?,
    private val search: suspend (String) -> List<SearchResult>,
    private val open: (SearchResult) -> Unit,
    private val press: (RemoteAction) -> Boolean = { false },
    private val library: PhoneLibrary? = null,
    private val canBrowse: () -> Boolean = active,
    private val playerPress: (RemoteAction) -> Boolean = { false },
) {
    suspend fun handle(body: JsonObject): JsonObject? {
        if (body.text("person") != profile.value) return null
        val action = body.text("action")
        if (action == "browse" || action == "art") {
            if (!canBrowse()) return null
            return library?.handle(body, canBrowse)
        }
        if (action == "press") {
            if (!canBrowse() || blocked()) return null
            val button = phoneButton(body.text("key")) ?: return null
            val accepted = if (active()) press(button) else playerPress(button)
            if (!accepted) return null
            return buildJsonObject { put("sent", true) }
        }
        if (!active()) return null
        if (action == "play") {
            if (blocked()) return null
            return library?.handle(body) { active() && !blocked() }
        }
        val text = body.text("text")?.takeIf { it.length <= 256 && it.none(Char::isISOControl) } ?: return null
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
