package com.garulf.overwatch.web.registry

import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.settings.ui.PLEX_LINK_URL
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun step(name: String, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): JsonObject =
    buildJsonObject {
        put("step", name)
        extra()
    }

internal fun plexStateJson(state: SignInState): JsonObject = when (state) {
    SignInState.Idle -> step("idle")
    SignInState.RequestingCode -> step("requesting")
    is SignInState.ShowCode -> step("code") {
        put("code", state.code)
        put("link", PLEX_LINK_URL)
        put("expiresAt", state.expiresAt)
    }
    SignInState.FindingServer -> step("finding")
    is SignInState.ChooseServer -> step("choose") {
        put(
            "servers",
            buildJsonArray {
                state.servers.forEach { add(buildJsonObject { put("id", it.machineId); put("name", it.name) }) }
            },
        )
    }
    is SignInState.Connected -> step("connected") { put("server", state.serverName) }
    is SignInState.Failed -> step("failed") { put("message", state.message) }
}

internal fun plexStatusName(status: PlexStatus): String = when (status) {
    PlexStatus.Loading -> "loading"
    PlexStatus.SignedOut -> "signedOut"
    PlexStatus.Ready -> "ready"
    PlexStatus.Unreachable -> "unreachable"
    PlexStatus.NeedsSignIn -> "needsSignIn"
    PlexStatus.NotLinked -> "notLinked"
}

internal fun pairingStateJson(state: PairingState): JsonObject = when (state) {
    PairingState.Idle -> step("idle")
    PairingState.Connecting -> step("connecting")
    is PairingState.ShowPin -> step("pin") {
        put("pin", state.pin)
        put("host", state.hostName)
    }
    is PairingState.Paired -> step("paired") { put("host", state.hostName) }
    is PairingState.Failed -> step("failed") { put("message", state.message) }
}

internal fun youtubeStateJson(state: YouTubeSignInState): JsonObject = when (state) {
    YouTubeSignInState.Idle -> step("idle")
    YouTubeSignInState.RequestingCode -> step("requesting")
    is YouTubeSignInState.ShowCode -> step("code") {
        put("code", state.userCode)
        put("link", state.verificationUrl)
        put("expiresAt", state.expiresAt)
    }
    YouTubeSignInState.Finishing -> step("finishing")
    is YouTubeSignInState.SignedIn -> step("signedIn") { put("account", state.accountTitle) }
    is YouTubeSignInState.Failed -> step("failed") { put("message", state.message) }
}
