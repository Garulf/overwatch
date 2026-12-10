package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.lockMessage
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.profile.ui.PinPad
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.color
import kotlinx.coroutines.launch

private const val PIN_LENGTH = 4
private const val NAME_HINT = "Up to 20 letters. Each person needs a different name."
private const val PICKER_NOTE =
    "A profile changes what this launcher shows: the Recent shelf, pins, hidden apps, Steam ID, Plex user, " +
        "YouTube channels, avatar and accent. Apps like YouTube, Steam Link and Plex keep one sign-in each, " +
        "so they stay signed in as whoever last used them."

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
    val profiles by actions.profiles.collectAsState(listOf(OWNER_SEED))
    val rule by actions.pickerRule.collectAsState(PickerRule.AFTER_30_MIN)
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(actions.openAddOnStart) }
    var addError by remember { mutableStateOf<String?>(null) }
    val addRefocus = rememberRefocus()
    val closeAdd = {
        adding = false
        addError = null
        addRefocus.pending = true
    }
    val visible = if (unlocked) profiles else profiles.filter { it.id == actions.active }

    SectionHeader("People on this TV")
    visible.forEach { profile ->
        key(profile.id.value) {
            SettingRow(
                title = profile.name,
                subtitle = profileRowSubtitle(profile),
                leading = { AvatarTile(profile, 18.dp) },
                onClick = { editing = if (editing == profile.id.value) null else profile.id.value },
            )
            if (editing == profile.id.value) {
                ProfileEditor(profile, unlocked, actions, onRemoved = { editing = null })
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
    SettingRow(
        title = "Show the picker",
        subtitle = "When the TV wakes after being off for a while",
        value = rule.label,
        onClick = { actions.setPickerRule(rule.next()) },
    )
    InfoRow(PICKER_NOTE)
}

private fun PickerRule.next() = PickerRule.entries[(ordinal + 1) % PickerRule.entries.size]

private fun AvatarArt.next() = AvatarArt.entries[(ordinal + 1) % AvatarArt.entries.size]

private fun AccentColor.next() = AccentColor.entries[(ordinal + 1) % AccentColor.entries.size]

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
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmRemovePin by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var plexOpen by remember { mutableStateOf(false) }
    val firstPin = remember { StringBuilder() }
    val nameRefocus = rememberRefocus()
    val pinRefocus = rememberRefocus()
    val plexRefocus = rememberRefocus()

    val closeName = {
        renaming = false
        nameError = null
        nameRefocus.pending = true
    }
    val closePin = {
        pinStep = null
        pinMessage = null
        firstPin.setLength(0)
        pinRefocus.pending = true
    }

    fun checkCurrent(pin: String, then: AfterCurrentPin) {
        pinBusy = true
        scope.launch {
            val result = actions.checkPin(profile.id, pin)
            pinBusy = false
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
                PinCheck.Wrong -> pinMessage = "Wrong PIN."
                is PinCheck.Locked -> pinMessage = lockMessage(result.untilMs, System.currentTimeMillis())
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
    SettingRow(
        title = "Avatar",
        value = profile.avatar.label,
        leading = { AvatarTile(profile, 18.dp) },
        onClick = { actions.setAvatar(profile.id, profile.avatar.next()) },
    )
    SettingRow(
        title = "Accent color",
        value = profile.accent.label,
        trailing = { Box(Modifier.size(12.dp).background(profile.accent.color, CircleShape)) },
        onClick = { actions.setAccent(profile.id, profile.accent.next()) },
    )
    SettingRow(
        title = if (profile.hasPin) "Change PIN" else "Set PIN",
        modifier = Modifier.focusRequester(pinRefocus.requester),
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
        PinEntry(
            title = pinTitle(step),
            message = pinMessage,
            enabled = !pinBusy,
            onComplete = ::onPinComplete,
            onClose = closePin,
        )
    }
    notice?.let { InfoRow(it) }
    if (unlocked) {
        SettingRow(
            title = "Plex user",
            value = plexUserValue(profile),
            modifier = Modifier.focusRequester(plexRefocus.requester),
            onClick = { plexOpen = !plexOpen },
        )
        if (plexOpen) {
            PlexUserPanel(
                profile = profile,
                actions = actions,
                onClose = {
                    plexOpen = false
                    plexRefocus.pending = true
                },
            )
        }
    }
    if (unlocked && !profile.id.isOwner) {
        SettingRow(title = "Remove ${profile.name}", onClick = { confirmRemove = true })
    }
    if (confirmRemovePin) {
        ConfirmDialog(
            prompt = "Remove ${profile.name}'s PIN?",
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
            prompt = "Remove ${profile.name}? Their shelf, pins and links on this TV are deleted. " +
                "Their accounts in other apps are untouched.",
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

private fun pinTitle(step: PinStep) = when (step) {
    is PinStep.Current -> "Enter your current PIN"
    PinStep.Choose -> "Choose a 4-digit PIN"
    PinStep.Confirm -> "Enter it again"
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
        PinEntry(
            title = "Enter ${pinUser.title}'s Plex PIN",
            message = pinMessage,
            enabled = !busy,
            onComplete = { pin -> link(pinUser, pin) },
            onClose = {
                askingPinFor = null
                pinMessage = null
            },
        )
        return
    }
    when (val current = state) {
        PlexPanelState.Loading -> InfoRow("Getting Plex Home users...")
        is PlexPanelState.Message -> InfoRow(current.text)
        is PlexPanelState.Users -> current.users.forEach { user ->
            key(user.uuid) {
                SettingRow(
                    title = user.title,
                    onClick = {
                        if (user.protected && !user.admin) {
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
            title = if (profile.id.isOwner) "Use the account owner" else "Don't use Plex",
            onClick = {
                actions.unlinkPlex(profile.id)
                onClose()
            },
        )
    }
}

@Composable
private fun PinEntry(title: String, message: String?, enabled: Boolean, onComplete: (String) -> Unit, onClose: () -> Unit) {
    val typed = remember { StringBuilder() }
    var filled by remember { mutableIntStateOf(0) }
    BackHandler(enabled = enabled, onBack = onClose)
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        PinPad(
            title = title,
            filled = filled,
            message = message,
            enabled = enabled,
            onDigit = { digit ->
                if (typed.length < PIN_LENGTH) {
                    typed.append(digit)
                    filled = typed.length
                    if (typed.length == PIN_LENGTH) {
                        val pin = typed.toString()
                        typed.setLength(0)
                        filled = 0
                        onComplete(pin)
                    }
                }
            },
            onDelete = {
                if (typed.isNotEmpty()) {
                    typed.setLength(typed.length - 1)
                    filled = typed.length
                }
            },
        )
    }
}
