package com.garulf.overwatch.web

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.web.registry.text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val HOME_BUTTON_NEEDED =
    "To control other apps, turn on Overwatch Home button in the TV's Accessibility settings."
internal const val BUTTON_UNAVAILABLE = "This TV can't send that button to other apps."

/** Sends phone buttons to whatever is on screen while the launcher is not in front. */
internal class OtherAppsRemote(
    private val viewer: () -> ProfileId?,
    private val available: () -> Boolean,
    private val audio: (RemoteAction) -> Boolean,
    private val homeButton: () -> ((RemoteAction) -> Boolean)?,
) {
    fun handle(body: JsonObject): JsonObject? {
        val person = viewer() ?: return null
        if (body.text("action") != "press" || body.text("person") != person.value || !available()) return null
        val button = phoneButton(body.text("key")) ?: return null
        if (audio(button)) return buildJsonObject { put("sent", true) }
        val press = homeButton() ?: return unsent(HOME_BUTTON_NEEDED)
        return if (press(button)) buildJsonObject { put("sent", true) } else unsent(BUTTON_UNAVAILABLE)
    }

    private fun unsent(help: String) = buildJsonObject {
        put("sent", false)
        put("help", help)
    }
}
