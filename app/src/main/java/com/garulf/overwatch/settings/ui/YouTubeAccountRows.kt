package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.channelCountLabel
import com.garulf.overwatch.youtube.oauth.YOUTUBE_CLIENT_REJECTED
import com.garulf.overwatch.youtube.oauth.YOUTUBE_NO_CLIENT
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

internal const val INVALID_CLIENT_ID = "A client ID ends in .apps.googleusercontent.com."
internal const val INVALID_CLIENT_SECRET = "Paste the client secret from the same Google Cloud client."
internal const val SYNCED_CHANNEL_PROMPT =
    "This channel comes from the profile's YouTube subscriptions. Unsubscribe on YouTube and it leaves the list at the next sync."
private const val NOT_SIGNED_IN = "Not signed in"
private const val SIGN_IN_AGAIN = "Signed out by Google. Sign in again."
private const val PLAYBACK_NOTE = "Videos open in the YouTube app, under the account signed in there."
private const val CLIENT_HINT = "From Google Cloud: Google Auth Platform, Clients, your TVs and Limited Input devices client."
private const val FORGET_PROMPT = "The channels synced from a Google account are taken off this profile. Channels added by hand stay."
private const val SIGN_OUT_PROMPT =
    "This profile forgets the Google account and the channels synced from it. Channels added by hand stay."
private const val REMOVE_CLIENT_PROMPT = "The client ID and secret are deleted from this TV. Profiles can't sync until they are added again."

private val clientIdPattern = Regex("^[0-9]+-[0-9a-z]+\\.apps\\.googleusercontent\\.com$")
private val clientSecretPattern = Regex("^[A-Za-z0-9_-]{10,100}$")
private val schemePrefix = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

class PeerSignOut(val devices: List<String>, val everywhere: (YouTubeAccount) -> Unit)

data class YouTubeAccountActions(
    val clientSet: Flow<Boolean>,
    val saveClient: (String, String) -> String?,
    val clearClient: () -> Unit,
    val account: Flow<YouTubeAccount?>,
    val syncedCount: Flow<Int>,
    val signIn: StateFlow<YouTubeSignInState>,
    val start: () -> Unit,
    val cancel: () -> Unit,
    val syncNow: suspend () -> SyncResult,
    val signOut: () -> Unit,
    val peerSignOut: () -> PeerSignOut? = { null },
) {
    companion object {
        val Unavailable = YouTubeAccountActions(
            clientSet = flowOf(false),
            saveClient = { _, _ -> null },
            clearClient = {},
            account = flowOf(null),
            syncedCount = flowOf(0),
            signIn = MutableStateFlow(YouTubeSignInState.Idle),
            start = {},
            cancel = {},
            syncNow = { SyncResult.NotSignedIn },
            signOut = {},
        )
    }
}

internal fun checkClientId(text: String): String? = if (clientIdPattern.matches(text.trim())) null else INVALID_CLIENT_ID

internal fun checkClientSecret(text: String): String? = if (clientSecretPattern.matches(text.trim())) null else INVALID_CLIENT_SECRET

internal fun withoutScheme(url: String): String = url.replace(schemePrefix, "")

internal fun youtubeCodePrompt(url: String): String =
    "Go to $url on your phone or computer, sign in to this profile's Google account and enter this code"

internal fun youtubeAccountSubtitle(account: YouTubeAccount?, syncedCount: Int, now: Instant, zone: ZoneId): String {
    if (account == null) return NOT_SIGNED_IN
    if (account.needsSignIn) return SIGN_IN_AGAIN
    val who = account.accountTitle?.let { "Signed in as $it" } ?: "Signed in"
    val synced = account.lastSyncAt?.let { "${channelCountLabel(syncedCount)} synced ${formatStatDate(it, now, zone)}" } ?: "not synced yet"
    return "$who · $synced"
}

internal fun syncResultMessage(result: SyncResult): String = when (result) {
    is SyncResult.Synced -> "Synced ${channelCountLabel(result.count)}"
    SyncResult.Failed -> "Couldn't reach YouTube. The saved list stays."
    SyncResult.NeedsSignIn -> SIGN_IN_AGAIN
    SyncResult.NotSignedIn -> NOT_SIGNED_IN
    SyncResult.NoClient -> YOUTUBE_NO_CLIENT
    SyncResult.ClientRejected -> YOUTUBE_CLIENT_REJECTED
}

private enum class Removal { LOCAL, EVERYWHERE }

private fun signOutPrompt(account: YouTubeAccount, peers: PeerSignOut): String {
    val name = account.accountTitle?.takeIf { it.isNotBlank() } ?: "this account"
    val devices = peers.devices.joinToString().ifBlank { "other TVs sharing this sign-in" }
    return "Remove $name from Overwatch on this TV and $devices? Offline TVs update when they reconnect. " +
        "Google may revoke access for other apps using the same Google Cloud project."
}

private enum class ClientStep { ID, SECRET }

private enum class Refocus { CLIENT, ACCOUNT }

@Composable
internal fun YouTubeAccountRows(actions: YouTubeAccountActions) {
    val clientSet by actions.clientSet.collectAsState(false)
    val account by actions.account.collectAsState(null)
    val syncedCount by actions.syncedCount.collectAsState(0)
    var refocus by remember { mutableStateOf<Refocus?>(null) }
    val clientRow = remember { FocusRequester() }
    val accountRow = remember { FocusRequester() }
    LaunchedEffect(refocus) {
        val target = refocus ?: return@LaunchedEffect
        withFrameNanos {}
        (if (target == Refocus.CLIENT) clientRow else accountRow).requestFocusIfAttached()
        refocus = null
    }

    ClientRows(actions, clientSet, Modifier.focusRequester(clientRow), onClosed = { refocus = Refocus.CLIENT })
    if (clientSet || account != null || syncedCount > 0) {
        AccountRows(actions, clientSet, account, syncedCount, Modifier.focusRequester(accountRow), onClosed = { refocus = Refocus.ACCOUNT })
    }
    InfoRow(PLAYBACK_NOTE)
}

@Composable
private fun ClientRows(actions: YouTubeAccountActions, clientSet: Boolean, rowModifier: Modifier, onClosed: () -> Unit) {
    var step by remember { mutableStateOf<ClientStep?>(null) }
    var pendingId by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmingRemove by remember { mutableStateOf(false) }
    val close = {
        step = null
        error = null
        pendingId = ""
        onClosed()
    }
    SettingRow(
        title = "Google Cloud client",
        value = if (clientSet) "Set" else "Not set",
        modifier = rowModifier,
        onClick = {
            error = null
            step = ClientStep.ID
        },
    )
    when (step) {
        ClientStep.ID -> key(ClientStep.ID) {
            TextEntryPanel(
                title = "OAuth client ID",
                initial = "",
                hint = CLIENT_HINT,
                error = error,
                onSubmit = { text ->
                    error = checkClientId(text)
                    if (error == null) {
                        pendingId = text.trim()
                        step = ClientStep.SECRET
                    }
                },
                onClose = close,
            )
        }
        ClientStep.SECRET -> key(ClientStep.SECRET) {
            TextEntryPanel(
                title = "OAuth client secret",
                initial = "",
                hint = null,
                error = error,
                secret = true,
                onSubmit = { text ->
                    error = actions.saveClient(pendingId, text.trim())
                    if (error == null) close()
                },
                onClose = close,
            )
        }
        null -> Unit
    }
    if (clientSet) SettingRow(title = "Remove Google Cloud client", onClick = { confirmingRemove = true })
    if (confirmingRemove) {
        ConfirmDialog(
            title = "Remove Google Cloud client?",
            prompt = REMOVE_CLIENT_PROMPT,
            confirmLabel = "Remove",
            onConfirm = {
                confirmingRemove = false
                actions.clearClient()
                onClosed()
            },
            onCancel = { confirmingRemove = false },
        )
    }
}

@Composable
private fun AccountRows(
    actions: YouTubeAccountActions,
    clientSet: Boolean,
    account: YouTubeAccount?,
    syncedCount: Int,
    rowModifier: Modifier,
    onClosed: () -> Unit,
) {
    val state by actions.signIn.collectAsState()
    val scope = rememberCoroutineScope()
    var panelOpen by remember { mutableStateOf(false) }
    val peers = actions.peerSignOut()
    var removal by remember(account, peers != null) { mutableStateOf<Removal?>(null) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    val cancel by rememberUpdatedState(actions.cancel)
    val closePanel = {
        panelOpen = false
        actions.cancel()
        onClosed()
    }
    val currentClosePanel by rememberUpdatedState(closePanel)
    BackHandler(enabled = panelOpen, onBack = closePanel)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && panelOpen) currentClosePanel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancel()
        }
    }
    LaunchedEffect(state) {
        if (panelOpen && state is YouTubeSignInState.SignedIn) {
            panelOpen = false
            onClosed()
        }
    }

    val now = remember(account) { Instant.now() }
    val zone = remember { ZoneId.systemDefault() }
    val signedIn = account != null && !account.needsSignIn
    if (clientSet) {
        SettingRow(
            title = "Google account",
            subtitle = youtubeAccountSubtitle(account, syncedCount, now, zone),
            modifier = rowModifier,
            onClick = {
                when {
                    panelOpen -> closePanel()
                    !signedIn -> {
                        panelOpen = true
                        actions.start()
                    }
                }
            },
        )
    }
    if (panelOpen && clientSet) SignInPanel(state, actions.start, onCancel = closePanel)
    if (signedIn && clientSet) {
        SettingRow(
            title = "Sync now",
            onClick = {
                syncMessage = "Syncing..."
                scope.launch { syncMessage = syncResultMessage(actions.syncNow()) }
            },
        )
        syncMessage?.let { InfoRow(it) }
    }
    val localAction = when {
        account == null -> "Forget synced channels"
        peers != null -> "Remove from this TV"
        else -> "Sign out of Google"
    }
    if (account != null || syncedCount > 0) {
        SettingRow(
            title = localAction,
            modifier = if (clientSet) Modifier else rowModifier,
            onClick = { removal = Removal.LOCAL },
        )
    }
    if (peers != null && signedIn) {
        SettingRow(title = "Sign out everywhere", onClick = { removal = Removal.EVERYWHERE })
    }
    val close = {
        removal = null
        syncMessage = null
        onClosed()
    }
    when (removal) {
        Removal.LOCAL -> ConfirmDialog(
            title = "$localAction?",
            prompt = when {
                account == null -> FORGET_PROMPT
                peers != null -> "This TV forgets the sign-in and synced channels. Other TVs stay signed in. Channels added by hand stay."
                else -> SIGN_OUT_PROMPT
            },
            confirmLabel = when {
                account == null -> "Forget"
                peers != null -> "Remove"
                else -> "Sign out"
            },
            onConfirm = {
                close()
                actions.signOut()
            },
            onCancel = { removal = null },
        )
        Removal.EVERYWHERE -> if (peers != null && account != null && signedIn) {
            ConfirmDialog(
                title = "Sign out everywhere?",
                prompt = signOutPrompt(account, peers),
                confirmLabel = "Sign out",
                onConfirm = {
                    close()
                    peers.everywhere(account)
                },
                onCancel = { removal = null },
            )
        }
        null -> Unit
    }
}

@Composable
private fun SignInPanel(state: YouTubeSignInState, start: () -> Unit, onCancel: () -> Unit) {
    when (state) {
        YouTubeSignInState.Idle, YouTubeSignInState.RequestingCode -> InfoRow("Getting a code...")
        is YouTubeSignInState.ShowCode ->
            DeviceCodePanel(state.userCode, youtubeCodePrompt(withoutScheme(state.verificationUrl)), state.verificationUrl, state.expiresAt)
        YouTubeSignInState.Finishing -> InfoRow("Finishing sign-in...")
        is YouTubeSignInState.SignedIn -> Unit
        is YouTubeSignInState.Failed -> {
            InfoRow(state.message)
            SettingRow(title = "Try again", onClick = start)
        }
    }
    SettingRow(title = "Cancel", onClick = onCancel)
}

@Composable
internal fun SyncedChannelDialog(onClose: () -> Unit) {
    SettingsDialog(
        title = "Subscribed on YouTube",
        onDismiss = onClose,
        buttons = { first -> DialogButton("OK", onClose, Modifier.focusRequester(first), DialogRole.PRIMARY) },
    ) {
        DialogText(SYNCED_CHANNEL_PROMPT, last = true)
    }
}
