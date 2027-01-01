package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.home.HomeBackground
import com.garulf.overwatch.home.rememberHomeTheme
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.activity.ActivityDashboard
import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.WRONG_PIN_MESSAGE
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.lockMessage
import com.garulf.overwatch.profile.ui.LocalLockClock
import com.garulf.overwatch.profile.ui.LockCountdownEffect
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.launch

internal const val LOCKED_SECTION = "Locked settings"
internal const val LOCKED_NOTE =
    "Locked settings need the owner's PIN, except for people allowed to change them. " +
        "Each person's avatar, accent, PIN and accounts stay their own."
internal const val LOCKED_NEEDS_PIN = "Set a PIN on the owner's profile so these locks apply."
internal const val CAN_CHANGE_TITLE = "Can change locked settings"
internal const val CAN_CHANGE_SUBTITLE = "Without the owner's PIN. Adding people and these permissions stay with the owner."
internal const val CAN_VIEW_CAMERAS_TITLE = "Can view cameras"
internal const val CAN_VIEW_CAMERAS_SUBTITLE = "Live cameras and recent clips from Frigate."
internal const val CAN_WATCH_LIVE_TITLE = "Can watch Live TV"
internal const val CAN_WATCH_LIVE_SUBTITLE = "Live channels from Plex. Live TV also has to be on in Integrations."
internal const val CAMERAS_NEED_PIN = "Set a PIN on the owner's profile before sharing cameras."
private const val NAME_HINT = "Up to 20 letters. Each person needs a different name."
private const val PICKER_NOTE =
    "A profile changes what this launcher shows: the Recent shelf, pins, hidden apps, Steam ID, Plex user, " +
        "YouTube channels, avatar and accent. Apps like YouTube, Steam Link and Plex keep one sign-in each, " +
        "so they stay signed in as whoever last used them."

internal fun removePrompt(name: String, tvs: List<String>): String =
    if (tvs.isEmpty()) {
        "Their shelf, pins and links on this TV are deleted. Their accounts in other apps are untouched."
    } else {
        "$name is also removed from ${tvList(tvs)}. Their shelf, pins and links on these TVs are deleted. " +
            "Offline TVs update when they reconnect. Their accounts in other apps are untouched."
    }

internal fun tvList(names: List<String>): String =
    if (names.size <= 2) names.joinToString(" and ") else names.dropLast(1).joinToString(", ") + " and " + names.last()

@Stable
private class RowRefocus(val requester: FocusRequester) {
    var pending by mutableStateOf(false)
}

@Composable
private fun rememberRefocus(): RowRefocus {
    val refocus = remember { RowRefocus(FocusRequester()) }
    LaunchedEffect(refocus.pending) {
        if (!refocus.pending) return@LaunchedEffect
        withFrameNanos {}
        refocus.requester.requestFocusIfAttached()
        refocus.pending = false
    }
    return refocus
}

@Composable
internal fun ProfilesPane(actions: ProfilesActions, unlocked: Boolean) {
    actions.returnToPicker?.let { returnToPicker ->
        SectionHeader("Separate app sign-ins", first = true)
        SettingRow(
            title = "Switch person",
            subtitle = "Choose a profile. Your apps will stay signed in.",
            onClick = returnToPicker,
        )
        val profiles by actions.profiles.collectAsState(emptyList())
        profiles.firstOrNull { it.id == actions.active }?.let { profile ->
            key(profile.id) {
                ActivityRow(profile, actions)
                if (unlocked) PlexUserRow(profile, actions)
            }
        }
        return
    }
    val profiles by actions.profiles.collectAsState(listOf(OWNER_SEED))
    val rule by actions.pickerRule.collectAsState(PickerRule.AFTER_30_MIN)
    val scope = rememberCoroutineScope()
    val openActive = expandSetting(Setting.ME.title)
    var editing by remember(openActive) { mutableStateOf(if (openActive) actions.active.value else null) }
    var adding by remember { mutableStateOf(actions.openAddOnStart) }
    var addError by remember { mutableStateOf<String?>(null) }
    val addRefocus = rememberRefocus()
    val closeAdd = {
        adding = false
        addError = null
        addRefocus.pending = true
    }
    val visible = if (unlocked) profiles else profiles.filter { it.id == actions.active }

    SectionHeader("People on this TV", first = true)
    visible.forEach { profile ->
        key(profile.id.value) {
            SettingRow(
                title = profile.name,
                modifier = if (profile.id == actions.active) Modifier.settingAnchor(Setting.ME.title) else Modifier,
                subtitle = profileRowSubtitle(profile),
                leading = { AvatarTile(profile, 18.dp) },
                onClick = { editing = if (editing == profile.id.value) null else profile.id.value },
            )
            if (profile.id == actions.active) ActivityRow(profile, actions)
            if (editing == profile.id.value) {
                ProfileEditor(profile, unlocked, actions, onRemoved = {
                    editing = null
                    addRefocus.pending = true
                })
            }
        }
    }
    if (!unlocked) return

    val atLimit = profiles.size >= MAX_PROFILES
    SettingRow(
        title = "Add a person",
        subtitle = if (atLimit) {
            "This TV has $MAX_PROFILES people. Remove one first."
        } else {
            "Name, avatar and accent. Then link their Steam ID, Plex user and YouTube channels."
        },
        modifier = Modifier.focusRequester(addRefocus.requester),
        onClick = { if (!atLimit) adding = true },
    )
    if (adding && !atLimit) {
        TextEntryPanel(
            title = "Name",
            initial = "",
            hint = NAME_HINT,
            error = addError,
            onSubmit = { text ->
                scope.launch {
                    when (val change = actions.add(text)) {
                        is ProfileChange.Done -> {
                            editing = change.profile.id.value
                            closeAdd()
                        }
                        is ProfileChange.Invalid -> addError = change.message
                    }
                }
            },
            onClose = closeAdd,
        )
    }
    MainUserRow("Show the picker") {
        ValueRow(
            title = "Show the picker",
            subtitle = "When the TV wakes after being off for a while",
            options = PickerRule.entries,
            current = rule,
            label = { it.label },
            onPick = actions.setPickerRule,
        )
    }
    LockedSettingsSection(actions, ownerHasPin = profiles.firstOrNull { it.id.isOwner }?.hasPin == true)
    val androidUsers = actions.androidUsers
    if (androidUsers == null) {
        InfoRow(PICKER_NOTE)
    } else {
        InfoRow("Profiles share app sign-ins unless you set up a separate Android user for that person.")
        val linked by androidUsers.linked.collectAsState()
        if (linked.isEmpty() && actions.active.isOwner) {
            ManagementRow(
                title = "Stop managing this TV",
                subtitle = "Remove Overwatch’s Device Owner role.",
                prompt = "Setting up separate Android users again will require enrolling this TV again without any accounts.",
                confirm = "Stop managing",
                action = androidUsers.release,
            )
        }
    }
}

@Composable
private fun ActivityRow(profile: Profile, actions: ProfilesActions) {
    val activity = actions.activity ?: return
    val viewer by activity.viewer.collectAsState()
    if (profile.id != activity.profile || viewer != profile.id) return
    var open by remember { mutableStateOf(false) }
    val refocus = rememberRefocus()
    SettingRow(
        title = Setting.ACTIVITY.title,
        subtitle = "Watch time, games played and most-used apps for ${profile.name}",
        modifier = Modifier.focusRequester(refocus.requester),
        onClick = { open = true },
    )
    if (open) {
        ActivityDashboard(profile, activity) {
            open = false
            refocus.pending = true
        }
    }
}

private enum class AfterCurrentPin { CHANGE, REMOVE }

private sealed interface PinStep {
    data class Current(val then: AfterCurrentPin) : PinStep
    data object Choose : PinStep
    data object Confirm : PinStep
}

@Composable
private fun ProfileEditor(profile: Profile, unlocked: Boolean, actions: ProfilesActions, onRemoved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var pinStep by remember { mutableStateOf<PinStep?>(null) }
    var pinMessage by remember { mutableStateOf<String?>(null) }
    var pinBusy by remember { mutableStateOf(false) }
    var pinLockedUntil by remember { mutableStateOf<Long?>(null) }
    val lockClock = LocalLockClock.current
    LockCountdownEffect(pinLockedUntil) { pinMessage = it }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmRemovePin by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val firstPin = remember { StringBuilder() }
    val nameRefocus = rememberRefocus()
    val pinRefocus = rememberRefocus()

    val closeName = {
        renaming = false
        nameError = null
        nameRefocus.pending = true
    }
    val closePin = {
        pinStep = null
        pinMessage = null
        pinLockedUntil = null
        firstPin.setLength(0)
        pinRefocus.pending = true
    }

    fun checkCurrent(pin: String, then: AfterCurrentPin) {
        pinBusy = true
        scope.launch {
            val result = actions.checkPin(profile.id, pin)
            pinBusy = false
            pinLockedUntil = null
            when (result) {
                PinCheck.Ok -> {
                    pinMessage = null
                    if (then == AfterCurrentPin.CHANGE) {
                        pinStep = PinStep.Choose
                    } else {
                        pinStep = null
                        confirmRemovePin = true
                    }
                }
                PinCheck.Wrong -> pinMessage = WRONG_PIN_MESSAGE
                is PinCheck.Locked -> {
                    pinLockedUntil = result.untilMs
                    pinMessage = lockMessage(result.untilMs, lockClock())
                }
            }
        }
    }

    fun savePin(pin: String) {
        firstPin.setLength(0)
        pinBusy = true
        scope.launch {
            actions.setPin(profile.id, pin)
            pinBusy = false
            notice = "PIN saved."
            closePin()
        }
    }

    fun onPinComplete(pin: String) {
        when (val step = pinStep) {
            is PinStep.Current -> checkCurrent(pin, step.then)
            PinStep.Choose -> {
                firstPin.setLength(0)
                firstPin.append(pin)
                pinMessage = null
                pinStep = PinStep.Confirm
            }
            PinStep.Confirm -> if (pin == firstPin.toString()) {
                savePin(pin)
            } else {
                firstPin.setLength(0)
                pinMessage = "The PINs don't match. Try again."
                pinStep = PinStep.Choose
            }
            null -> Unit
        }
    }

    SettingRow(
        title = "Name",
        value = profile.name,
        modifier = Modifier.focusRequester(nameRefocus.requester),
        onClick = {
            nameError = null
            renaming = true
        },
    )
    if (renaming) {
        TextEntryPanel(
            title = "Name",
            initial = profile.name,
            hint = NAME_HINT,
            error = nameError,
            onSubmit = { text ->
                scope.launch {
                    when (val change = actions.rename(profile.id, text)) {
                        is ProfileChange.Done -> closeName()
                        is ProfileChange.Invalid -> nameError = change.message
                    }
                }
            },
            onClose = closeName,
        )
    }
    ValueRow(
        title = "Avatar",
        options = AvatarArt.entries,
        current = profile.avatar,
        label = { it.label },
        onPick = { actions.setAvatar(profile.id, it) },
        leading = { AvatarTile(profile, 18.dp) },
    )
    AccentRow(profile.accent) { actions.setAccent(profile.id, it) }
    SettingRow(
        title = if (profile.hasPin) "Change PIN" else "Set PIN",
        modifier = Modifier.settingAnchor(Setting.PIN.title).focusRequester(pinRefocus.requester),
        onClick = {
            notice = null
            pinMessage = null
            pinStep = if (!unlocked && profile.hasPin) PinStep.Current(AfterCurrentPin.CHANGE) else PinStep.Choose
        },
    )
    if (profile.hasPin) {
        SettingRow(
            title = "Remove PIN",
            onClick = {
                notice = null
                pinMessage = null
                if (!unlocked) pinStep = PinStep.Current(AfterCurrentPin.REMOVE) else confirmRemovePin = true
            },
        )
    }
    pinStep?.let { step ->
        PinDialog(
            title = pinDialogTitle(step, profile.hasPin),
            prompt = pinTitle(step),
            message = pinMessage,
            busy = pinBusy,
            onComplete = ::onPinComplete,
            onClose = closePin,
        )
    }
    notice?.let { InfoRow(it) }
    if (unlocked && !profile.id.isOwner) {
        val locks by actions.locks.collectAsState(SettingsLocks())
        ToggleRow(
            title = CAN_CHANGE_TITLE,
            subtitle = CAN_CHANGE_SUBTITLE,
            on = profile.id in locks.allowed,
            onToggle = { actions.setCanChangeSettings(profile.id, it) },
        )
        val people by actions.profiles.collectAsState(emptyList())
        if (people.any { it.id.isOwner && it.hasPin }) {
            ToggleRow(
                title = CAN_VIEW_CAMERAS_TITLE,
                subtitle = CAN_VIEW_CAMERAS_SUBTITLE,
                on = profile.id in locks.cameraViewers,
                onToggle = { actions.setCanViewCameras(profile.id, it) },
            )
        } else {
            InfoRow(CAN_VIEW_CAMERAS_TITLE, CAMERAS_NEED_PIN)
        }
        ToggleRow(
            title = CAN_WATCH_LIVE_TITLE,
            subtitle = CAN_WATCH_LIVE_SUBTITLE,
            on = profile.id in locks.liveViewers,
            onToggle = { actions.setCanWatchLive(profile.id, it) },
        )
    }
    if (unlocked) {
        val users = actions.androidUsers
        val linked = users?.linked?.collectAsState()?.value?.contains(profile.id) == true
        if (linked) {
            InfoRow("Switch to ${profile.name} and choose Settings > Profiles > Plex user.")
        } else {
            PlexUserRow(profile, actions)
        }
        if (!profile.id.isOwner && users != null) {
            if (actions.active.isOwner) {
                AndroidProfileRow(profile, users, linked)
            } else {
                InfoRow("Switch to the owner profile to manage separate sign-ins.")
            }
        }
        if (!profile.id.isOwner && !linked) SettingRow(title = "Remove ${profile.name}", onClick = { confirmRemove = true })
        if (!linked && !profile.id.isOwner && actions.active.isOwner) {
            actions.kidsSession?.let { KidsControls(profile, actions, it) }
        }
    }
    var theme by rememberHomeTheme(profile.id)
    ValueRow(
        title = "Home background", options = HomeBackground.entries, current = theme.background,
        label = { it.label }, onPick = { theme = theme.copy(background = it) },
    )
    ToggleRow("Match Home accent to artwork", "Uses the profile accent in Low effects", on = theme.dynamic) {
        theme = theme.copy(dynamic = it)
    }
    if (confirmRemovePin) {
        ConfirmDialog(
            title = "Remove PIN?",
            prompt = "${profile.name}'s profile will open without a PIN.",
            confirmLabel = "Remove",
            onConfirm = {
                confirmRemovePin = false
                pinRefocus.pending = true
                actions.removePin(profile.id)
            },
            onCancel = {
                confirmRemovePin = false
                pinRefocus.pending = true
            },
        )
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove ${profile.name}?",
            prompt = removePrompt(profile.name, actions.pairedTvs(profile.id)),
            confirmLabel = "Remove",
            onConfirm = {
                confirmRemove = false
                onRemoved()
                actions.remove(profile.id)
            },
            onCancel = { confirmRemove = false },
        )
    }
}

@Composable
private fun LockedSettingsSection(actions: ProfilesActions, ownerHasPin: Boolean) {
    val locks by actions.locks.collectAsState(SettingsLocks())
    SectionHeader(LOCKED_SECTION)
    InfoRow(if (ownerHasPin) LOCKED_NOTE else LOCKED_NEEDS_PIN)
    SettingsArea.entries.forEach { area ->
        key(area) {
            MainUserRow(area.label) {
                ToggleRow(
                    title = area.label,
                    subtitle = area.detail,
                    on = area in locks.locked,
                    onToggle = { actions.setAreaLocked(area, it) },
                )
            }
        }
    }
}

private fun pinDialogTitle(step: PinStep, hasPin: Boolean) = when {
    step == PinStep.Current(AfterCurrentPin.REMOVE) -> "Remove PIN"
    hasPin -> "Change PIN"
    else -> "Set PIN"
}

private fun pinTitle(step: PinStep) = when (step) {
    is PinStep.Current -> "Enter your current PIN"
    PinStep.Choose -> "Choose a 4-digit PIN"
    PinStep.Confirm -> "Enter it again"
}

@Composable
private fun PlexUserRow(profile: Profile, actions: ProfilesActions) {
    var open by remember { mutableStateOf(false) }
    val refocus = rememberRefocus()
    SettingRow(
        title = "Plex user",
        value = plexUserValue(profile),
        modifier = Modifier.focusRequester(refocus.requester),
        onClick = { open = !open },
    )
    if (open) {
        PlexUserPanel(profile, actions) {
            open = false
            refocus.pending = true
        }
    }
}

private sealed interface PlexPanelState {
    data object Loading : PlexPanelState
    data class Message(val text: String) : PlexPanelState
    data class Users(val users: List<PlexHomeUser>) : PlexPanelState
}

@Composable
private fun PlexUserPanel(profile: Profile, actions: ProfilesActions, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<PlexPanelState>(PlexPanelState.Loading) }
    var askingPinFor by remember { mutableStateOf<PlexHomeUser?>(null) }
    var pinMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        state = when (val result = actions.plexUsers()) {
            is HomeUsersResult.Ok ->
                if (result.users.isEmpty()) PlexPanelState.Message("No Plex Home users on this account.") else PlexPanelState.Users(result.users)
            HomeUsersResult.NotSignedIn -> PlexPanelState.Message("Sign in to Plex in Integrations first.")
            HomeUsersResult.Unreachable -> PlexPanelState.Message("Couldn't reach plex.tv.")
        }
    }
    BackHandler(enabled = askingPinFor == null, onBack = onClose)

    fun link(user: PlexHomeUser, pin: String?) {
        busy = true
        scope.launch {
            val result = actions.linkPlex(profile.id, user, pin)
            busy = false
            when (result) {
                LinkResult.Linked -> onClose()
                LinkResult.WrongPin -> pinMessage = "Plex didn't accept that PIN."
                LinkResult.NotSignedIn -> {
                    askingPinFor = null
                    state = PlexPanelState.Message("Sign in to Plex in Integrations first.")
                }
                LinkResult.Unreachable -> {
                    askingPinFor = null
                    state = PlexPanelState.Message("Couldn't reach plex.tv.")
                }
            }
        }
    }

    val pinUser = askingPinFor
    if (pinUser != null) {
        PinDialog(
            title = "Link Plex user",
            prompt = "Enter ${pinUser.title}'s Plex PIN",
            message = pinMessage,
            busy = busy,
            onComplete = { pin -> link(pinUser, pin) },
            onClose = {
                askingPinFor = null
                pinMessage = null
            },
        )
    }
    when (val current = state) {
        PlexPanelState.Loading -> InfoRow("Getting Plex Home users...")
        is PlexPanelState.Message -> InfoRow(current.text)
        is PlexPanelState.Users -> current.users.forEach { user ->
            key(user.uuid) {
                SettingRow(
                    title = user.title,
                    onClick = {
                        if (actions.requiresPlexPin(user)) {
                            pinMessage = null
                            askingPinFor = user
                        } else {
                            link(user, null)
                        }
                    },
                )
            }
        }
    }
    if (state != PlexPanelState.Loading) {
        SettingRow(
            title = if (profile.id.isOwner && !actions.managedSecondary) "Use the account owner" else "Don't use Plex",
            onClick = {
                actions.unlinkPlex(profile.id)
                onClose()
            },
        )
    }
}
