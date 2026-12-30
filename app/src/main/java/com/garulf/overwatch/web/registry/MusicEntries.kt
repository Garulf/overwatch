package com.garulf.overwatch.web.registry

import com.garulf.overwatch.settings.ui.MUSIC_ACCESS
import com.garulf.overwatch.settings.ui.MUSIC_ADDRESS_HINT
import com.garulf.overwatch.settings.ui.MUSIC_TITLE
import com.garulf.overwatch.settings.ui.MUSIC_TOKEN_HINT
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MISSING_LOGIN = "Enter the address and password."

private fun answer(problem: String?) = if (problem == null) ActionResult.Ok() else ActionResult.Invalid(problem)

internal fun musicEntry() = integration(
    id = "music.connection",
    label = MUSIC_TITLE,
    subtitle = "$MUSIC_ACCESS $MUSIC_ADDRESS_HINT $MUSIC_TOKEN_HINT",
    kind = Kind.Flow,
    covers = setOf("music.address", "music.connect", "music.disconnect"),
    read = { ctx -> ctx.actions.music.address.json { address -> buildJsonObject { put("connected", address != null) } } },
    actions = mapOf(
        "connect" to { ctx, args ->
            val address = args.text("address")?.trim()
            val password = args.text("password")
            if (address.isNullOrEmpty() || password.isNullOrEmpty()) {
                ActionResult.Invalid(MISSING_LOGIN)
            } else {
                answer(ctx.actions.music.connect(address, args.text("user").orEmpty().trim(), password))
            }
        },
        "disconnect" to { ctx, _ -> answer(ctx.actions.music.disconnect()) },
    ),
)
