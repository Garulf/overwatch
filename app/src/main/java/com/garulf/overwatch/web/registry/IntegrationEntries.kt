package com.garulf.overwatch.web.registry

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.displayLabel
import com.garulf.overwatch.settings.ui.HOME_ASSISTANT_ACCESS
import com.garulf.overwatch.settings.ui.HOME_ASSISTANT_NETWORK
import com.garulf.overwatch.settings.ui.LIVE_TV_DESCRIPTION
import com.garulf.overwatch.settings.ui.LIVE_FREE_DESCRIPTION
import com.garulf.overwatch.settings.ui.LIVE_FREE_LABEL
import com.garulf.overwatch.settings.ui.LIVE_REST_DESCRIPTION
import com.garulf.overwatch.settings.ui.LIVE_REST_LABEL
import com.garulf.overwatch.settings.ui.LIVE_TUNER_DESCRIPTION
import com.garulf.overwatch.settings.ui.LIVE_TUNER_LABEL
import com.garulf.overwatch.settings.ui.LIVE_TV_LABEL
import com.garulf.overwatch.settings.ui.PLEX_PLAYER_DESCRIPTION
import com.garulf.overwatch.settings.ui.PLEX_PLAYER_LABEL
import com.garulf.overwatch.settings.ui.STREAM_CLIENT_LABEL
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SYNCED_CHANNEL_PROMPT
import com.garulf.overwatch.settings.ui.addChannelOrLog
import com.garulf.overwatch.settings.ui.checkClientId
import com.garulf.overwatch.settings.ui.checkClientSecret
import com.garulf.overwatch.settings.ui.gamingPcAddressError
import com.garulf.overwatch.settings.ui.steamSubtitle
import com.garulf.overwatch.settings.ui.syncResultMessage
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.parseChannelId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap

private typealias Body = suspend (EntryContext, JsonObject) -> ActionResult

private const val SEARCH_FAILED = "Can't reach the weather service"
private const val SEARCH_AGAIN = "Search again, then pick a place."
private const val EXPECTED_TEXT = "Expected text."
private const val MIN_QUERY_LENGTH = 2

internal fun integration(
    id: String,
    label: String,
    kind: Kind,
    covers: Set<String>,
    scope: Scope = Scope.DEVICE,
    gate: Gate = Gate.AREA,
    subtitle: String? = null,
    read: (EntryContext) -> Flow<JsonElement>,
    write: (suspend (EntryContext, JsonElement) -> WriteResult)? = null,
    actions: Map<String, Body> = emptyMap(),
) = SettingEntry(
    id = id,
    category = SettingsCategory.INTEGRATIONS,
    label = label,
    subtitle = subtitle,
    gate = gate,
    scope = scope,
    kind = kind,
    covers = covers,
    read = read,
    write = write,
    actions = actions,
)

private fun textWrite(apply: suspend (EntryContext, String) -> WriteResult): suspend (EntryContext, JsonElement) -> WriteResult =
    { ctx, value -> value.asText()?.let { apply(ctx, it) } ?: WriteResult.Invalid(EXPECTED_TEXT) }

private fun errorOrOk(error: String?): WriteResult = error?.let { WriteResult.Invalid(it) } ?: WriteResult.Ok

private fun plainAction(run: (EntryContext) -> Unit): Body = { ctx, _ ->
    run(ctx)
    ActionResult.Ok()
}

private fun placesJson(places: List<GeoLocation>): JsonArray = buildJsonArray {
    places.forEachIndexed { index, place ->
        add(buildJsonObject { put("index", index); put("label", place.displayLabel()) })
    }
}

private fun weatherLocationEntry(): SettingEntry {
    val lastSearch = ConcurrentHashMap<String, List<GeoLocation>>()
    val search: Body = { ctx, args ->
        val query = args.text("query").orEmpty().trim()
        if (query.length < MIN_QUERY_LENGTH) {
            lastSearch.remove(ctx.client)
            ActionResult.Ok(JsonArray(emptyList()))
        } else {
            try {
                val places = ctx.actions.searchPlaces(query)
                lastSearch[ctx.client] = places
                ActionResult.Ok(placesJson(places))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ActionResult.Invalid(SEARCH_FAILED)
            }
        }
    }
    val set: Body = { ctx, args ->
        val place = args.int("index")?.let { lastSearch[ctx.client]?.getOrNull(it) }
        if (place == null) {
            ActionResult.Invalid(SEARCH_AGAIN)
        } else {
            ctx.actions.setLocation(place)
            ActionResult.Ok()
        }
    }
    return integration(
        id = "weather.location",
        label = "Location",
        kind = Kind.Flow,
        covers = setOf("searchPlaces", "setLocation", "settings.location"),
        read = { ctx ->
            ctx.settings.json { settings ->
                buildJsonObject { put("label", settings.location?.displayLabel()) }
            }
        },
        actions = mapOf(
            "search" to search,
            "set" to set,
            "clear" to plainAction { it.actions.setLocation(null) },
        ),
    )
}

private fun plexEntry() = integration(
    id = "plex.account",
    label = "Plex",
    kind = Kind.Flow,
    covers = setOf("plex.state", "plex.status", "plex.serverName", "plex.start", "plex.cancel", "plex.choose", "plex.signOut", "settings.plexServer"),
    read = { ctx ->
        val plex = ctx.actions.plex
        combine(plex.state, plex.status, plex.serverName) { state, status, server ->
            buildJsonObject {
                put("state", plexStateJson(state))
                put("status", plexStatusName(status))
                put("server", server)
            }
        }
    },
    actions = mapOf(
        "start" to plainAction { it.actions.plex.start() },
        "cancel" to plainAction { it.actions.plex.cancel() },
        "choose" to { ctx, args ->
            val id = args.text("id")
            if (id.isNullOrBlank()) {
                ActionResult.Invalid("Pick a server from the list.")
            } else {
                ctx.actions.plex.choose(id)
                ActionResult.Ok()
            }
        },
        "signOut" to plainAction { it.actions.plex.signOut() },
    ),
)

private fun plexPlayerEntry() = integration(
    id = "plex.builtInPlayer",
    label = PLEX_PLAYER_LABEL,
    subtitle = PLEX_PLAYER_DESCRIPTION,
    kind = Kind.Toggle,
    covers = setOf("plex.setBuiltInPlayer", "settings.builtInPlexPlayer"),
    read = { ctx -> ctx.settings.json { JsonPrimitive(it.builtInPlexPlayer) } },
    write = toggleWrite { ctx, on -> ctx.actions.plex.setBuiltInPlayer(on) },
)

private fun liveTvEntry() = integration(
    id = "plex.liveTv",
    label = LIVE_TV_LABEL,
    subtitle = LIVE_TV_DESCRIPTION,
    kind = Kind.Toggle,
    gate = Gate.OWNER,
    covers = setOf("plex.setLiveTv", "settings.liveTv"),
    read = { ctx -> ctx.settings.json { JsonPrimitive(it.liveTv) } },
    write = toggleWrite { ctx, on -> ctx.actions.plex.setLiveTv(on) },
)

private fun liveFreeEntry() = integration(
    id = "plex.liveFree",
    label = LIVE_FREE_LABEL,
    subtitle = LIVE_FREE_DESCRIPTION,
    kind = Kind.Toggle,
    gate = Gate.OWNER,
    covers = setOf("plex.setLiveFree", "settings.liveFree"),
    read = { ctx -> ctx.settings.json { JsonPrimitive(it.liveFree) } },
    write = toggleWrite { ctx, on -> ctx.actions.plex.setLiveFree(on) },
)

private fun liveTunerEntry() = integration(
    id = "plex.liveTuner",
    label = LIVE_TUNER_LABEL,
    subtitle = LIVE_TUNER_DESCRIPTION,
    kind = Kind.Toggle,
    gate = Gate.OWNER,
    covers = setOf("plex.setLiveTuner", "plex.checkTuner", "settings.liveTuner"),
    read = { ctx -> ctx.settings.json { JsonPrimitive(it.liveTuner) } },
    write = toggleWrite { ctx, on -> ctx.actions.plex.setLiveTuner(on) },
)

private fun liveRestEntry() = integration(
    id = "plex.liveChangeOnRest",
    label = LIVE_REST_LABEL,
    subtitle = LIVE_REST_DESCRIPTION,
    kind = Kind.Toggle,
    gate = Gate.OWNER,
    covers = setOf("plex.setLiveChangeOnRest", "settings.liveChangeOnRest"),
    read = { ctx -> ctx.settings.json { JsonPrimitive(it.liveChangeOnRest) } },
    write = toggleWrite { ctx, on -> ctx.actions.plex.setLiveChangeOnRest(on) },
)

private fun steamEntries() = listOf(
    integration(
        id = "steam.apiKey",
        label = "API key",
        kind = Kind.Secret,
        covers = setOf("steam.keySet", "steam.saveKey", "steam.clearKey"),
        read = { ctx -> ctx.actions.steam.keySet.json { buildJsonObject { put("set", it) } } },
        write = textWrite { ctx, text -> errorOrOk(ctx.actions.steam.saveKey(text)) },
        actions = mapOf("clear" to plainAction { it.actions.steam.clearKey() }),
    ),
    integration(
        id = "steam.id",
        label = "SteamID64",
        kind = Kind.Text(""),
        covers = setOf("steam.steamId", "steam.saveSteamId", "settings.steamIds"),
        scope = Scope.PERSON,
        read = { ctx -> ctx.actions.steam.steamId.json { JsonPrimitive(it.orEmpty()) } },
        write = textWrite { ctx, text -> errorOrOk(ctx.actions.steam.saveSteamId(text)) },
    ),
    integration(
        id = "steam.status",
        label = "Steam",
        kind = Kind.Info,
        covers = setOf("steam.status"),
        scope = Scope.PERSON,
        read = { ctx ->
            val steam = ctx.actions.steam
            combine(steam.status, steam.keySet, steam.steamId) { status, keySet, id ->
                JsonPrimitive(steamSubtitle(status, keySet, id))
            }
        },
    ),
)

private fun steamGridEntry() = integration(
    id = "steamgrid.key",
    label = "SteamGridDB",
    kind = Kind.Secret,
    covers = setOf("grid.enabled", "grid.rejected", "grid.setKey"),
    read = { ctx ->
        combine(ctx.actions.grid.enabled, ctx.actions.grid.rejected) { enabled, rejected ->
            buildJsonObject {
                put("set", enabled)
                put("rejected", rejected)
            }
        }
    },
    write = textWrite { ctx, text -> errorOrOk(ctx.actions.grid.setKey(text)) },
    actions = mapOf("clear" to plainAction { it.actions.grid.setKey(null) }),
)

private fun moonlightEntries() = listOf(
    integration(
        id = "moonlight.host",
        label = "Gaming PC",
        kind = Kind.Text("IP address or host name, for example 10.0.0.80"),
        covers = setOf("moonlight.config", "moonlight.setAddress", "settings.gameHost"),
        read = { ctx -> ctx.actions.moonlight.config.json { JsonPrimitive(it?.address.orEmpty()) } },
        write = textWrite { ctx, text ->
            val error = gamingPcAddressError(text)
            if (error == null) ctx.actions.moonlight.setAddress(text)
            errorOrOk(error)
        },
    ),
    integration(
        id = "moonlight.pairing",
        label = "Moonlight",
        kind = Kind.Flow,
        covers = setOf("moonlight.paired", "moonlight.pairing", "moonlight.moonlightInstalled", "moonlight.start", "moonlight.cancel", "moonlight.forget"),
        read = { ctx ->
            val moonlight = ctx.actions.moonlight
            combine(moonlight.pairing, moonlight.paired) { state, paired ->
                buildJsonObject {
                    put("state", pairingStateJson(state))
                    put("paired", paired)
                    put("installed", moonlight.moonlightInstalled())
                }
            }
        },
        actions = mapOf(
            "start" to plainAction { it.actions.moonlight.start() },
            "cancel" to plainAction { it.actions.moonlight.cancel() },
            "forget" to plainAction { it.actions.moonlight.forget() },
        ),
    ),
    integration(
        id = "moonlight.streamClient",
        label = STREAM_CLIENT_LABEL,
        kind = Kind.Choice(streamClientOptions),
        covers = setOf("moonlight.streaming", "moonlight.setStreaming", "settings.streaming.client"),
        read = { ctx -> ctx.actions.moonlight.streaming.json { JsonPrimitive(it.client.name) } },
        write = choiceWrite(streamClientOptions) { ctx, choice ->
            ctx.actions.moonlight.setStreaming { it.copy(client = StreamClient.valueOf(choice)) }
        },
    ),
)

private val streamClientOptions = StreamClient.entries.map { Kind.Option(it.name, it.label) }

private fun youtubeEntries() = listOf(
    integration(
        id = "youtube.channels",
        label = "Channels",
        kind = Kind.ListOf(listOf("remove")),
        covers = setOf("youtube.channels", "youtube.addChannel", "youtube.removeChannel", "youtube.refresh", "youtube.status", "youtube.youtubeInstalled", "settings.youtubeChannels", "settings.youtubeAccountChannels"),
        scope = Scope.PERSON,
        read = { ctx ->
            ctx.actions.youtube.channels.json { channels ->
                buildJsonArray {
                    channels.forEach { info ->
                        add(buildJsonObject { put("id", info.id.value); put("title", info.title ?: info.id.value); put("synced", info.synced) })
                    }
                }
            }
        },
        actions = mapOf(
            "add" to { ctx, args ->
                val error = addChannelOrLog(ctx.actions.youtube, args.text("text").orEmpty())
                error?.let { ActionResult.Invalid(it) } ?: ActionResult.Ok()
            },
            "remove" to { ctx, args ->
                val id = args.text("id")?.let { parseChannelId(it) }
                if (id == null) {
                    ActionResult.Invalid("Pick a channel from the list.")
                } else {
                    val known = ctx.actions.youtube.channels.first().firstOrNull { it.id == id }
                    when {
                        known == null -> ActionResult.Stale
                        known.synced -> ActionResult.Invalid(SYNCED_CHANNEL_PROMPT)
                        else -> {
                            ctx.actions.youtube.removeChannel(id)
                            ActionResult.Ok()
                        }
                    }
                }
            },
            "refresh" to plainAction { it.actions.youtube.refresh() },
        ),
    ),
    integration(
        id = "youtube.client",
        label = "Google Cloud client",
        kind = Kind.Secret,
        covers = setOf("youtube.account.clientSet", "youtube.account.saveClient", "youtube.account.clearClient"),
        read = { ctx -> ctx.actions.youtube.account.clientSet.json { buildJsonObject { put("set", it) } } },
        write = { ctx, value ->
            val body = value as? JsonObject
            val id = body?.text("clientId")?.trim()
            val secret = body?.text("clientSecret")?.trim()
            val error = when {
                id == null || secret == null -> "Send a client ID and a client secret."
                else -> checkClientId(id) ?: checkClientSecret(secret) ?: ctx.actions.youtube.account.saveClient(id, secret)
            }
            errorOrOk(error)
        },
        actions = mapOf("clear" to plainAction { it.actions.youtube.account.clearClient() }),
    ),
    integration(
        id = "youtube.account",
        label = "Google account",
        kind = Kind.Flow,
        covers = setOf(
            "youtube.account.account", "youtube.account.syncedCount", "youtube.account.signIn", "youtube.account.start",
            "youtube.account.cancel", "youtube.account.syncNow", "youtube.account.signOut",
        ),
        scope = Scope.PERSON,
        read = { ctx ->
            val account = ctx.actions.youtube.account
            combine(account.signIn, account.account, account.syncedCount, account.clientSet) { state, who, synced, clientSet ->
                buildJsonObject {
                    put("state", youtubeStateJson(state))
                    put("account", who?.accountTitle)
                    put("signedIn", who != null && !who.needsSignIn)
                    put("needsSignIn", who?.needsSignIn == true)
                    put("syncedCount", synced)
                    put("clientSet", clientSet)
                }
            }
        },
        actions = mapOf(
            "start" to plainAction { it.actions.youtube.account.start() },
            "cancel" to plainAction { it.actions.youtube.account.cancel() },
            "syncNow" to { ctx, _ ->
                val result = ctx.actions.youtube.account.syncNow()
                val message = syncResultMessage(result)
                if (result is SyncResult.Synced) {
                    ActionResult.Ok(buildJsonObject { put("message", message) })
                } else {
                    ActionResult.Invalid(message)
                }
            },
            "signOut" to plainAction { it.actions.youtube.account.signOut() },
        ),
    ),
)

private fun homeAssistantEntry() = integration(
    id = "homeAssistant.connection",
    label = "Home Assistant controls",
    subtitle = "$HOME_ASSISTANT_ACCESS $HOME_ASSISTANT_NETWORK",
    kind = Kind.Secret,
    covers = setOf("homeAssistant.address", "homeAssistant.connect", "homeAssistant.disconnect"),
    read = { ctx ->
        ctx.actions.homeAssistant.address.json { address -> buildJsonObject { put("set", address != null) } }
    },
    write = { ctx, value ->
        val body = value as? JsonObject
        val address = body?.text("address")?.trim()
        val token = body?.text("token")?.trim()
        if (address.isNullOrEmpty() || token.isNullOrEmpty()) {
            WriteResult.Invalid("Enter the Home Assistant server URL and a long-lived access token.")
        } else {
            errorOrOk(ctx.actions.homeAssistant.connect(address, token))
        }
    },
    actions = mapOf(
        "clear" to { ctx, _ ->
            val error = ctx.actions.homeAssistant.disconnect()
            if (error == null) ActionResult.Ok() else ActionResult.Invalid(error)
        },
    ),
)

private fun statusReceiverEntry() = integration(
    id = "statusReceiver.enabled",
    label = "Receive status indicators",
    subtitle = "Accept Perch status updates on this network. Use only on a trusted LAN.",
    kind = Kind.Toggle,
    covers = emptySet(),
    read = { ctx ->
        val status = ctx.status
        if (status == null) {
            flowOf(JsonNull)
        } else {
            combine(status.receiverEnabled, status.settings) { enabled, settings ->
                buildJsonObject {
                    put("enabled", enabled)
                    put("needsStatusBar", !settings.enabled)
                }
            }
        }
    },
    write = { ctx, value ->
        val on = value.asBoolean()
        val status = ctx.status
        when {
            on == null -> WriteResult.Invalid("Expected true or false.")
            status == null -> WriteResult.Invalid("The status bar is not available on this TV.")
            else -> {
                status.enableReceiver(on)
                WriteResult.Ok
            }
        }
    },
)

fun integrationEntries(): List<SettingEntry> =
    listOf(weatherLocationEntry(), plexEntry(), plexPlayerEntry(), liveTvEntry(), liveFreeEntry(), liveTunerEntry(), liveRestEntry()) + steamEntries() + steamGridEntry() +
        moonlightEntries() + streamingEntries() + youtubeEntries() + homeAssistantEntry() + musicEntry() + frigateEntry() + statusReceiverEntry()
