package com.garulf.overwatch.web.registry

import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.FrigateConnect
import com.garulf.overwatch.cameras.frigateFailure
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.ui.FRIGATE_ACCESS
import com.garulf.overwatch.settings.ui.FRIGATE_ADDRESS_HINT
import com.garulf.overwatch.settings.ui.FRIGATE_ADMIN
import com.garulf.overwatch.settings.ui.FRIGATE_NEEDS_PIN
import com.garulf.overwatch.settings.ui.FRIGATE_TITLE
import com.garulf.overwatch.settings.ui.FrigateActions
import com.garulf.overwatch.settings.ui.SET_ON_MAIN_USER
import java.io.IOException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MISSING_LOGIN = "Enter the address, username and password."
private const val UNKNOWN_STREAM = "That stream isn't available anymore. Load the streams again."

private typealias FrigateBody = suspend (EntryContext, JsonObject) -> ActionResult

private fun blockedReason(actions: FrigateActions, people: List<Profile>): String? = when {
    !actions.mainUser -> SET_ON_MAIN_USER
    people.none { it.id.isOwner && it.hasPin } -> FRIGATE_NEEDS_PIN
    else -> null
}

private fun reportingFailure(run: FrigateBody): FrigateBody = { ctx, args ->
    try {
        run(ctx, args)
    } catch (e: IOException) {
        ActionResult.Invalid(frigateFailure(e).reason)
    }
}

private val connect: FrigateBody = { ctx, args ->
    val frigate = ctx.actions.frigate
    val blocked = blockedReason(frigate, ctx.actions.profiles.profiles.first())
    val address = args.text("address")?.trim()
    val user = args.text("user")?.trim()
    val password = args.text("password")
    if (blocked != null) {
        ActionResult.Invalid(blocked)
    } else if (address.isNullOrEmpty() || user.isNullOrEmpty() || password.isNullOrEmpty()) {
        ActionResult.Invalid(MISSING_LOGIN)
    } else {
        when (val answer = frigate.connect(address, user, password, args.text("trusted"))) {
            FrigateConnect.Connected -> ActionResult.Ok()
            is FrigateConnect.Untrusted -> ActionResult.Ok(buildJsonObject { put("fingerprint", answer.fingerprint) })
            is FrigateConnect.Failed -> ActionResult.Invalid(answer.reason)
        }
    }
}

private fun streamsJson(cameras: List<Camera>, chosen: Map<String, String>): JsonArray = buildJsonArray {
    cameras.filter { it.streams.size > 1 }.forEach { camera ->
        add(
            buildJsonObject {
                put("id", camera.id)
                put("name", camera.name)
                put("stream", camera.overview(chosen[camera.id]).name)
                put(
                    "options",
                    buildJsonArray {
                        camera.streams.forEach { add(buildJsonObject { put("value", it.name); put("label", it.label) }) }
                    },
                )
            },
        )
    }
}

private val streams = reportingFailure { ctx, _ ->
    val frigate = ctx.actions.frigate
    ActionResult.Ok(streamsJson(frigate.cameras(), frigate.details.first()?.overview.orEmpty()))
}

private val setStream = reportingFailure { ctx, args ->
    val frigate = ctx.actions.frigate
    val camera = frigate.cameras().firstOrNull { it.id == args.text("camera") }
    val stream = camera?.streams?.firstOrNull { it.name == args.text("stream") }
    if (camera == null || stream == null) {
        ActionResult.Invalid(UNKNOWN_STREAM)
    } else {
        frigate.setOverview(camera.id, stream.name)
        ActionResult.Ok()
    }
}

private val disconnect = reportingFailure { ctx, _ ->
    ctx.actions.frigate.disconnect()
    ActionResult.Ok()
}

internal fun frigateEntry() = integration(
    id = "frigate.connection",
    label = FRIGATE_TITLE,
    subtitle = "$FRIGATE_ACCESS $FRIGATE_ADDRESS_HINT",
    kind = Kind.Flow,
    gate = Gate.OWNER,
    covers = setOf(
        "frigate.mainUser", "frigate.details", "frigate.connect", "frigate.disconnect", "frigate.cameras", "frigate.setOverview",
    ),
    read = { ctx ->
        val frigate = ctx.actions.frigate
        combine(frigate.details, ctx.actions.profiles.profiles) { details, people ->
            buildJsonObject {
                put("connected", details != null)
                put("blocked", blockedReason(frigate, people))
                put("warning", FRIGATE_ADMIN.takeIf { details?.admin == true })
            }
        }
    },
    actions = mapOf("connect" to connect, "disconnect" to disconnect, "streams" to streams, "setStream" to setStream),
)
