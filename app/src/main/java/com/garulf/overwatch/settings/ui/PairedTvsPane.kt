package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.LifecycleStartEffect
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.sync.Directory
import com.garulf.overwatch.sync.PairedTvs
import com.garulf.overwatch.sync.PairingUi
import com.garulf.overwatch.sync.Plan
import com.garulf.overwatch.sync.data.PIN
import com.garulf.overwatch.sync.data.SyncChoice
import com.garulf.overwatch.sync.data.SyncConflict
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

internal val LocalPairedTvs = staticCompositionLocalOf<AppContainer?> { null }

internal const val SYNC_SWITCH_TITLE = "Sync with paired TVs"

internal fun syncNotes(peerName: String, plan: Plan?, local: Directory?, remote: Directory?, outdated: Boolean): List<String> =
    buildList {
        if (outdated) add("Update Overwatch on $peerName to keep syncing")
        if (plan == null || local == null || remote == null) return@buildList
        addAll(plan.leftOut(local, remote))
        for (id in plan.skipHere) {
            val name = local.person(id)?.name ?: continue
            add("$name was removed on $peerName. Delete their separate app data here to remove them too.")
        }
    }

internal enum class PeerStep { NONE, OPEN_THERE, REVIEW, STARTING, WAITING, START }

internal fun peerStep(
    connected: Boolean,
    directories: Boolean,
    linked: Boolean,
    setup: Boolean,
    invited: Boolean,
    pending: Boolean,
): PeerStep = when {
    !connected -> PeerStep.NONE
    !directories -> if (linked) PeerStep.NONE else PeerStep.OPEN_THERE
    invited -> PeerStep.REVIEW
    linked -> PeerStep.NONE
    setup -> PeerStep.STARTING
    pending -> PeerStep.WAITING
    else -> PeerStep.START
}

@Composable
internal fun SyncSwitch(on: Boolean, modifier: Modifier = Modifier, onToggle: (Boolean) -> Unit) {
    ToggleRow(
        SYNC_SWITCH_TITLE,
        "People, house settings and playback follow on every paired TV. Screen size and Low effects stay per TV.",
        on,
        modifier = modifier,
        onToggle = onToggle,
    )
}

@Composable
internal fun PairedTvsRow() {
    val app = LocalPairedTvs.current ?: return
    if (app.managedUsers.secondary) return
    val sync = app.pairedTvs
    val lan by sync.lan.state.collectAsState()
    val people by app.settingsStore.profiles.collectAsState(emptyList())
    val syncOn by app.settingsStore.tvSyncEnabled.collectAsState(true)
    val scope = rememberCoroutineScope()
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
        subtitle = "Sync people, settings and playback with your other TVs",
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
    val switch = remember { FocusRequester() }
    val settingUp = ui.setups.isNotEmpty()
    LaunchedEffect(settingUp) {
        if (settingUp) {
            withFrameNanos {}
            switch.requestFocusIfAttached()
        }
    }
    InfoRow("This TV", value = app.deviceName())
    SyncSwitch(syncOn, Modifier.focusRequester(switch)) { scope.launch { app.settingsStore.setTvSyncEnabled(it) } }
    ui.message?.let { InfoRow(it) }
    if (!lan.pairingOpen) lan.error?.let { InfoRow(it) }
    TvPairingControls(
        lan, focusOnOpen = unlocked,
        open = sync.lan::openPairing, join = sync.lan::joinPairing, close = sync.lan::closePairing,
        pair = sync.lan::pair,
    )
    for (peer in lan.peers) key(peer.pairingId) {
        PairedTv(peer, peer.id in lan.connected, syncOn, ui, sync)
    }
    if (ui.access.isNotEmpty() && ui.links.isNotEmpty()) {
        SectionHeader("Shared sign-ins")
        val devices = lan.peers.filter { it.id in ui.links }.joinToString { it.name }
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
private fun PairedTv(peer: LanPeer, connected: Boolean, enabled: Boolean, ui: PairingUi, sync: PairedTvs) {
    val id = peer.id
    val local = ui.local
    val other = ui.directories[id]
    val link = ui.links[id]?.takeIf { it.pairing == peer.pairingId }
    val setup = ui.setups[id]?.takeIf { link == null }
    val invitation = ui.invitations[id]
    var confirm by remember(invitation, link?.conflicts, link?.plan?.id) { mutableStateOf<String?>(null) }
    SectionHeader(peer.name)
    val last = link?.synced?.let { "Last synced " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) }
    InfoRow(if (connected) "Connected" else "Offline", last ?: if (link != null) "Waiting for first sync" else "Not syncing")
    syncNotes(peer.name, link?.plan, local, other, id in ui.outdated).forEach { InfoRow(it) }
    if (link != null && id !in ui.outdated) {
        val pending = ui.pending[id]
        val reviews = ui.reviews[id].orEmpty()
        val live = id in ui.live && !link.initial && (link.conflicts.isEmpty() || reviews.isNotEmpty())
        InfoRow(syncStatus(peer.name, enabled, connected, live, reviews.size, pending != null, id in ui.remoteReview))
        if (enabled && connected && live && pending == null) {
            for (review in reviews) key(link.route, review) {
                ReviewChange(peer.name, review) { choice -> sync.resolve(id, link.route, choice) }
            }
        }
    }
    val step = peerStep(
        connected && id !in ui.outdated, directories = local != null && other != null, linked = link != null, setup = setup != null,
        invited = invitation != null, pending = id in ui.waiting || id in ui.approvals,
    )
    when (step) {
        PeerStep.NONE -> Unit
        PeerStep.OPEN_THERE -> InfoRow("Open Paired TVs on ${peer.name} to start syncing.")
        PeerStep.REVIEW -> if (local != null && other != null && invitation != null) {
            Review(local, other, peer.name, invitation.reversed(), invitation.addHere)
            SettingRow("Accept and sync") { confirm = "accept" }
            SettingRow("Decline") { sync.respond(id, invitation, false) }
        }
        PeerStep.STARTING -> InfoRow("Starting sync…")
        PeerStep.WAITING -> InfoRow("Waiting for approval on ${peer.name}")
        PeerStep.START -> SettingRow("Start syncing with ${peer.name}", "${peer.name} needs to accept.") { sync.startSyncing(id) }
    }
    if (link != null) SettingRow("Stop syncing") { confirm = "detach" }
    SettingRow("Forget TV") { confirm = "forget" }
    val action = confirm ?: return
    val title = when (action) {
        "forget" -> "Forget ${peer.name}?"
        "detach" -> "Stop syncing with ${peer.name}?"
        else -> "Start syncing with ${peer.name}?"
    }
    ConfirmDialog(
        title,
        when (action) {
            "detach", "forget" -> "Both TVs keep settings and sign-ins already shared. Revoke provider access separately to remove existing credentials."
            else -> "Sync people, PINs, house settings, supported sign-ins and playback. Conflicting PINs and sign-ins wait for your review."
        },
        if (action == "forget") "Forget" else "Confirm",
        onConfirm = {
            confirm = null
            when (action) {
                "forget", "detach" -> sync.disconnect(id, action == "forget")
                "accept" -> invitation?.let { sync.respond(id, it, true) }
            }
        },
        onCancel = { confirm = null },
    )
}

internal fun syncStatus(
    room: String,
    enabled: Boolean,
    connected: Boolean,
    live: Boolean,
    reviews: Int,
    pending: Boolean,
    remoteReview: Boolean,
): String = when {
    !enabled -> "Sync and Resume paused. Turn on sync to continue."
    !connected -> "Sync continues automatically when $room reconnects."
    !live -> "Waiting for sync on $room…"
    pending -> "Checking your choice with $room…"
    reviews > 0 -> {
        val count = if (reviews == 1) "1 change" else "$reviews changes"
        "Review $count to restore Resume. Other changes still sync."
    }
    remoteReview -> "Review changes on $room to restore Resume. Other changes still sync."
    else -> "Sync active. Resume is on."
}

@Composable
internal fun ReviewChange(room: String, review: SyncConflict, resolve: (SyncChoice) -> Unit) {
    if (review.nameTaken) {
        val detail = "Another profile here uses a name from $room. Rename that profile or keep this TV’s names."
        SettingRow(review.label, detail, value = "Keep here") {
            resolve(SyncChoice(review, keepHere = true))
        }
        return
    }
    if (review.retryOnly) {
        SettingRow(review.label, "Sign in on this TV or check the connection and try again.", value = "Retry") {
            resolve(SyncChoice(review, keepHere = false))
        }
        return
    }
    val here = "This TV · ${review.here}"
    val there = "$room · ${review.there}"
    val detail = if (review.needsSignIn) "Couldn’t verify the sign-in. Keep this TV’s sign-in or retry." else "$here   /   $there"
    val row = remember { FocusRequester() }
    var choosing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    LaunchedEffect(restore) {
        if (!restore) return@LaunchedEffect
        withFrameNanos {}
        row.requestFocusIfAttached()
        restore = false
    }
    val dismiss = {
        choosing = false
        confirm = false
        restore = true
    }
    SettingRow(review.label, detail, value = "Choose", modifier = Modifier.focusRequester(row)) { choosing = true }
    if (choosing) SettingsOverlay(onDismiss = dismiss) {
        ChoiceModal(
            title = review.label,
            groups = listOf(listOf(ModalRow(true, here), ModalRow(false, there))),
            onChoose = { keepHere ->
                choosing = false
                if (!keepHere && review.weakensLock) confirm = true else resolve(SyncChoice(review, keepHere))
            },
            onDismiss = dismiss,
        )
    }
    if (confirm) ConfirmDialog(
        title = review.label,
        prompt = if (review.key == PIN) "Remove this PIN on this TV? Anyone can open this profile."
            else "This gives more access to settings on this TV. Use the access from $room?",
        confirmLabel = if (review.key == PIN) "Remove PIN" else "Allow access",
        onConfirm = { confirm = false; resolve(SyncChoice(review, keepHere = false)) },
        onCancel = dismiss,
    )
}

private fun PickerPerson.preview() = name + if (locked) " · PIN set" else " · No PIN"

@Composable
private fun Review(here: Directory, there: Directory, room: String, plan: Plan, addedThere: Set<String> = emptySet()) {
    for ((id, remote) in plan.links) {
        val person = here.person(id)?.preview() ?: "Add here"
        val match = if (remote in addedThere) "Add there" else there.person(remote)?.preview() ?: continue
        InfoRow(person, "$room · $match")
    }
    InfoRow("This TV", here.preferences)
    InfoRow(room, there.preferences)
    for (label in here.sharedAccounts(plan.links.keys, plan.settings)) InfoRow("This TV", label)
    for (label in there.sharedAccounts(plan.links.values, plan.settings)) InfoRow(room, label)
    val preferred = if (plan.preferHere) "this TV" else room
    InfoRow("Initial choices", "Keep configured settings. Use $preferred to break ties. Review conflicting PINs and sign-ins separately.")
}
