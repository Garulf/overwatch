package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.LifecycleStartEffect
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.newProfileId
import com.garulf.overwatch.sync.Directory
import com.garulf.overwatch.sync.PairedTvs
import com.garulf.overwatch.sync.PairingUi
import com.garulf.overwatch.sync.Plan
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.sync.lan.LanState
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.text.DateFormat
import java.util.Date
import kotlin.random.Random

internal val LocalPairedTvs = staticCompositionLocalOf<AppContainer?> { null }

@Composable
internal fun PairedTvsRow() {
    val app = LocalPairedTvs.current ?: return
    if (app.managedUsers.secondary) return
    val sync = app.pairedTvs
    val lan by sync.lan.state.collectAsState()
    val people by app.settingsStore.profiles.collectAsState(emptyList())
    val owner = people.singleOrNull { it.id == OWNER_SEED.id } ?: return
    var open by remember(owner.pinHash) { mutableStateOf(false) }
    var unlocked by remember(open) { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(restore) {
        if (restore) {
            withFrameNanos {}
            row.requestFocusIfAttached()
            restore = false
        }
    }
    SettingRow(
        title = "Paired TVs",
        subtitle = "Sync your profiles and settings and pick up where you left off",
        value = if (lan.peers.isEmpty()) "Set up" else "${lan.connected.size} of ${lan.peers.size} connected",
        modifier = Modifier.focusRequester(row),
        onClick = { open = !open },
    )
    if (!open) return
    BackHandler {
        open = false
        restore = true
    }
    if (owner.hasPin && !unlocked) {
        OwnerGatePane(owner.name, { app.pinGate.check(owner.id, it) }) { unlocked = true }
        return
    }
    LifecycleStartEffect(sync) {
        sync.manage(true)
        onStopOrDispose {
            sync.manage(false)
            unlocked = false
        }
    }
    val ui by sync.state.collectAsState()
    InfoRow("This TV", value = app.deviceName())
    ui.message?.let { InfoRow(it) }
    lan.error?.let { InfoRow(it) }
    TvPairingControls(
        lan, focusOnOpen = unlocked,
        open = sync.lan::openPairing, close = sync.lan::closePairing,
        pair = sync.lan::pair, confirm = sync.lan::confirm, reject = sync.lan::reject,
    )
    for (peer in lan.peers) key(peer.pairingId) {
        PairedTv(peer, peer.id in lan.connected, ui, sync)
    }
    if (ui.access.isNotEmpty() && ui.links.values.any { it.plan.settings }) {
        SectionHeader("Shared sign-ins")
        val devices = lan.peers.filter { ui.links[it.id]?.plan?.settings == true }.joinToString { it.name }
        for (account in ui.access) key(account) {
            var remove by remember(devices) { mutableStateOf(false) }
            SettingRow(account.label, "Remove this connection from all linked TVs", value = "Sign out everywhere") {
                remove = true
            }
            if (remove) ConfirmDialog(
                "Sign out of ${account.label} everywhere?",
                "Remove this connection from Overwatch on this TV and $devices. Offline TVs update on reconnect. " +
                    "To block access on forgotten TVs, revoke the connection or rotate the key with ${account.label}.",
                "Sign out everywhere", { remove = false; sync.removeEverywhere(account) }, { remove = false },
            )
        }
    }
}

@Composable
internal fun TvPairingControls(
    lan: LanState,
    focusOnOpen: Boolean,
    open: () -> Unit,
    close: () -> Unit,
    pair: (String) -> Unit,
    confirm: (String) -> Unit,
    reject: () -> Unit,
) {
    val action = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (focusOnOpen) {
            withFrameNanos {}
            action.requestFocusIfAttached()
        }
    }
    val pending = lan.pairing
    val (title, subtitle, activate) = when {
        pending != null -> {
            val status = if (pending.confirmed) "Waiting for confirmation on ${pending.peer.name}" else "Connecting to ${pending.peer.name}"
            Triple("Cancel", status, reject)
        }
        lan.pairingOpen -> Triple("Stop looking for TVs", "Choose Pair another TV on both TVs, then select a TV on one screen.", close)
        else -> Triple("Pair another TV", "Choose this on both TVs on the same home network.", open)
    }
    SettingRow(title, subtitle, modifier = Modifier.focusRequester(action), onClick = activate)
    if (pending?.code != null && !pending.confirmed) {
        ConfirmDialog(
            "Pair with ${pending.peer.name}?",
            "Check both TVs. Only confirm if both show ${pending.code}. Choose what to sync after pairing.",
            "Codes match", { confirm(pending.code) }, reject, DialogRole.PRIMARY, "Cancel",
        )
    } else if (pending == null && lan.pairingOpen) {
        for (tv in lan.nearby) key(tv.id) {
            SettingRow(tv.name, value = "Pair") {
                action.requestFocusIfAttached()
                pair(tv.id)
            }
        }
    }
}

@Composable
private fun PairedTv(peer: LanPeer, connected: Boolean, ui: PairingUi, sync: PairedTvs) {
    val id = peer.id
    val local = ui.local
    val other = ui.directories[id]
    val link = ui.links[id]?.takeIf { it.pairing == peer.pairingId }
    var edit by remember(link?.plan?.id) { mutableStateOf(false) }
    var confirm by remember(ui.invitations[id], link?.conflicts, link?.plan?.id) { mutableStateOf<String?>(null) }
    SectionHeader(peer.name)
    val last = link?.synced?.let { "Last synced " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) }
    InfoRow(if (connected) "Connected" else "Offline", last ?: if (link != null) "Waiting for first sync" else "Choose what to share")
    if (link != null) {
        val names = link.plan.links.keys.mapNotNull { local?.person(it)?.name }
        if (names.isNotEmpty()) InfoRow("Linked profiles", names.joinToString())
        ToggleRow("Share playback", "Show Resume here for the same viewer. Both TVs need notification access.", link.plan.playback) {
            sync.sharing(id, it)
        }
        if (link.conflicts.isNotEmpty()) {
            InfoRow("Review changes", link.conflicts.joinToString())
            if (connected) {
                SettingRow("Keep this TV's changes") { confirm = "local" }
                SettingRow("Use ${peer.name}'s changes") { confirm = "remote" }
            }
        }
    }
    val invitation = ui.invitations[id]
    when {
        !connected -> Unit
        local == null || other == null -> InfoRow("Open Paired TVs on ${peer.name} to review profiles.")
        invitation != null -> {
            val incoming = invitation.reversed()
            Review(local, other, peer.name, incoming, invitation.addHere)
            SettingRow("Accept and sync") { confirm = "accept" }
            SettingRow("Decline") { sync.respond(id, invitation, false) }
        }
        id in ui.waiting || id in ui.approvals -> InfoRow("Waiting for approval on ${peer.name}")
        !edit -> SettingRow(if (link == null) "Choose what to sync" else "Change linked profiles") { edit = true }
        else -> MatchPeople(local, other, peer, link?.plan) { sync.propose(id, it) }
    }
    if (link != null) SettingRow("Stop syncing") { confirm = "detach" }
    SettingRow("Forget TV") { confirm = "forget" }
    val action = confirm ?: return
    val title = when (action) {
        "forget" -> "Forget ${peer.name}?"
        "detach" -> "Stop syncing with ${peer.name}?"
        "accept" -> "Start syncing with ${peer.name}?"
        "local" -> "Keep this TV's changes?"
        else -> "Use ${peer.name}'s changes?"
    }
    ConfirmDialog(
        title,
        when (action) {
            "detach", "forget" -> "Both TVs keep settings and sign-ins already shared. Revoke provider access separately to remove existing credentials."
            "accept" -> "Both TVs will share the selected profiles, their PINs and supported Overwatch sign-ins. The initial choice can replace existing values."
            else -> "Apply this choice to the conflicting PINs and sign-ins on both TVs. A missing PIN can remove a lock."
        },
        if (action == "forget") "Forget" else "Confirm",
        onConfirm = {
            confirm = null
            when (action) {
                "forget", "detach" -> sync.disconnect(id, action == "forget")
                "accept" -> invitation?.let { sync.respond(id, it, true) }
                else -> sync.resolve(id, action == "local")
            }
        },
        onCancel = { confirm = null },
    )
}

private const val ADD = "+"

private fun PickerPerson.preview() = name + if (locked) " · PIN set" else " · No PIN"

@Composable
private fun Review(here: Directory, there: Directory, room: String, plan: Plan, addedThere: Set<String> = emptySet()) {
    for ((id, remote) in plan.links) {
        val person = here.person(id)?.preview() ?: "Add here"
        val match = if (remote in addedThere) "Add there" else there.person(remote)?.preview() ?: continue
        InfoRow(person, "$room · $match")
    }
    if (plan.settings) {
        InfoRow("This TV", here.preferences)
        InfoRow(room, there.preferences)
    }
    for (label in here.accounts) InfoRow("This TV", label)
    for (label in there.accounts) InfoRow(room, label)
    InfoRow("Initial choices", "Use " + (if (plan.preferHere) "this TV" else room) +
        " for differences. Playback sharing " + (if (plan.playback) "on" else "off") + ".")
}

@Composable
private fun MatchPeople(here: Directory, there: Directory, peer: LanPeer, existing: Plan?, submit: (Plan) -> Unit) {
    var choices by remember { mutableStateOf(existing?.links?.entries?.associate { it.value to it.key }.orEmpty()) }
    var settings by remember { mutableStateOf(existing?.settings ?: true) }
    var playback by remember { mutableStateOf(existing?.playback ?: true) }
    var preferHere by remember { mutableStateOf(true) }
    val owner = OWNER_SEED.id.value
    for (remote in there.people) key(remote.id) {
        val ids = here.people.filter { local ->
            (local.id == owner) == (remote.id == owner) && (local.id in here.managed) == (remote.id in there.managed) &&
                choices.none { it.value == local.id && it.key != remote.id }
        }.map { it.id }
        val add = remote.id != owner && remote.id !in there.managed && here.people.none { it.name.equals(remote.name, true) } &&
            here.people.size + choices.count { it.value == ADD && it.key != remote.id } < MAX_PROFILES
        val options = listOf("") + ids + if (add) listOf(ADD) else emptyList()
        ValueRow(
            title = remote.name + " on " + peer.name, options = options,
            current = choices[remote.id]?.takeIf { it in options }.orEmpty(),
            label = { value -> when (value) {
                "" -> "Skip"
                ADD -> "Add here"
                else -> here.person(value)?.name.orEmpty()
            } },
            onPick = { value -> choices = choices + (remote.id to value) },
            subtitle = if (remote.id in there.managed) "Match to a separate Android user" else remote.preview(),
        )
    }
    ToggleRow("Launcher settings and integrations", "Includes supported Overwatch credentials", settings) { settings = it }
    ToggleRow("Share playback", "Show Resume here for linked profiles", playback) { playback = it }
    ValueRow("For initial differences", listOf(true, false), preferHere, { if (it) "Use this TV" else peer.name }, { preferHere = it })
    val plan = remember(choices, settings, playback, preferHere, here, there) {
        val links = mutableMapOf<String, String>()
        val added = mutableSetOf<String>()
        val taken = here.people.map { it.id }.toMutableSet()
        choices.forEach { (remote, local) ->
            if (local.isNotEmpty() && there.person(remote) != null) {
                val id = if (local == ADD) newProfileId(Random.Default, taken).value.also {
                    added += it
                    taken += it
                } else local
                links[id] = remote
            }
        }
        Plan(links = links, addHere = added, preferHere = preferHere, settings = settings, playback = playback)
            .reviewed(here, there)
    }
    if (plan.valid(here, there)) {
        Review(here, there, peer.name, plan)
        var confirming by remember(plan) { mutableStateOf(false) }
        SettingRow("Send for approval", "Linked profiles share PINs, app preferences and supported account sign-ins.") { confirming = true }
        if (confirming) ConfirmDialog(
            "Share with ${peer.name}?",
            "Check the people and initial choices on both TVs. Approving on the other TV starts two-way sync and can replace PINs and sign-ins.",
            "Send", { confirming = false; submit(plan) }, { confirming = false }, DialogRole.PRIMARY,
        )
    }
}
