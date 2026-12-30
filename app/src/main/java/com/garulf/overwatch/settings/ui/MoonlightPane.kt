package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.stream.StreamCodec
import com.garulf.overwatch.stream.StreamingSettings
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalInk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val ADDRESS_HINT = "IP address or host name, for example 10.0.0.80"
private const val NOT_INSTALLED = "Moonlight isn't installed on this TV."
private const val INVALID_ADDRESS = "Enter an IP address or host name, with no http:// or port."
private const val MAX_HOST_NAME = 253
private val IPV4 = Regex("""^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")
private val HOST_LABEL = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
private val NUMERIC_LABEL = Regex("^\\d+$")

/** Null when the text is blank (clears the PC) or an IPv4, IPv6 or host name the GameStream client can address. */
fun gamingPcAddressError(text: String): String? {
    val address = text.trim()
    val valid = address.isEmpty() || IPV4.matches(address) || isIpv6Literal(address) || isHostName(address)
    return if (valid) null else INVALID_ADDRESS
}

private fun isIpv6Literal(address: String) =
    ':' in address && !address.startsWith("[") && "http://[$address]/".toHttpUrlOrNull() != null

private fun isHostName(address: String): Boolean {
    val labels = address.split('.')
    return address.length <= MAX_HOST_NAME && labels.all(HOST_LABEL::matches) && !labels.all(NUMERIC_LABEL::matches)
}

data class MoonlightActions(
    val config: StateFlow<GameHostConfig?>,
    val paired: Flow<Boolean>,
    val pairing: StateFlow<PairingState>,
    val moonlightInstalled: () -> Boolean,
    val setAddress: (String) -> Unit,
    val start: () -> Unit,
    val cancel: () -> Unit,
    val forget: () -> Unit,
    val savedHosts: Flow<List<GameHostConfig>> = flowOf(emptyList()),
    val streaming: Flow<StreamingSettings> = flowOf(StreamingSettings()),
    val setStreaming: ((StreamingSettings) -> StreamingSettings) -> Unit = {},
    val tenBitCodecs: suspend () -> Set<StreamCodec> = { emptySet() },
) {
    companion object {
        val Unavailable = MoonlightActions(
            config = MutableStateFlow(null),
            paired = flowOf(false),
            pairing = MutableStateFlow(PairingState.Idle),
            moonlightInstalled = { false },
            setAddress = {},
            start = {},
            cancel = {},
            forget = {},
        )
    }
}

internal fun moonlightSubtitle(config: GameHostConfig?, paired: Boolean): String = when {
    config == null -> "Not set up"
    paired -> listOfNotNull(config.name, config.address, "Paired").joinToString(" · ")
    else -> "${config.address} · Not paired"
}

internal fun wakeOnLanLine(config: GameHostConfig): String = "Wake-on-LAN: ${config.mac ?: "Not known yet"}"

internal fun pinPrompt(hostName: String) =
    "Enter this PIN on $hostName, on Moonshine's Clients page or in its pairing notification."

internal fun forgetPrompt(hostName: String) =
    "This TV forgets its pairing with $hostName. Also remove Overwatch from Moonshine's Clients page."

private enum class FocusTarget { PAIR, FORGET }

private fun PairingState.inProgress() = this is PairingState.Connecting || this is PairingState.ShowPin || this is PairingState.Failed

@Composable
internal fun MoonlightIntegration(actions: MoonlightActions) {
    val config by actions.config.collectAsState()
    val paired by actions.paired.collectAsState(false)
    val pairing by actions.pairing.collectAsState()
    val initiallyExpanded = expandSetting("Moonlight")
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var adding by remember { mutableStateOf(false) }
    var editingAddress by remember { mutableStateOf(false) }
    var addressError by remember { mutableStateOf<String?>(null) }
    var confirmingForget by remember { mutableStateOf(false) }
    var focusTarget by remember { mutableStateOf<FocusTarget?>(null) }
    var sawPanel by remember { mutableStateOf(false) }
    var refocusAddress by remember { mutableStateOf(false) }
    val addressRow = remember { FocusRequester() }
    val pairRow = remember { FocusRequester() }
    val forgetRow = remember { FocusRequester() }
    val cancelRow = remember { FocusRequester() }
    val cancel by rememberUpdatedState(actions.cancel)
    val panelOpen = pairing.inProgress()
    val panelOpenNow by rememberUpdatedState(panelOpen)

    val closePanel = {
        focusTarget = FocusTarget.PAIR
        actions.cancel()
    }
    val currentClosePanel by rememberUpdatedState(closePanel)
    BackHandler(enabled = panelOpen, onBack = closePanel)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && panelOpenNow) currentClosePanel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancel()
        }
    }
    LaunchedEffect(pairing::class) {
        if (!panelOpen) return@LaunchedEffect
        withFrameNanos {}
        cancelRow.requestFocusIfAttached()
    }
    LaunchedEffect(paired, panelOpen) {
        if (panelOpen) sawPanel = true
        else if (paired && sawPanel) {
            sawPanel = false
            focusTarget = FocusTarget.FORGET
        }
    }
    LaunchedEffect(focusTarget, paired, panelOpen) {
        val target = focusTarget ?: return@LaunchedEffect
        withFrameNanos {}
        val row = if (target == FocusTarget.PAIR) pairRow else forgetRow
        if (row.requestFocusIfAttached()) focusTarget = null
    }
    LaunchedEffect(refocusAddress) {
        if (!refocusAddress) return@LaunchedEffect
        withFrameNanos {}
        addressRow.requestFocusIfAttached()
        refocusAddress = false
    }

    SettingRow(
        title = "Moonlight",
        subtitle = moonlightSubtitle(config, paired),
        onClick = {
            expanded = !expanded
            if (!expanded) editingAddress = false
        },
    )
    if (!expanded) return
    val openSetting = LocalOpenSetting.current
    SettingRow("Controllers", "Pair, test and check batteries in Device settings") {
        openSetting(Setting.CONTROLLERS, Setting.MOONLIGHT.title)
    }

    MainUserRow("Gaming PC") {
        SettingRow(
            title = "Gaming PC",
            value = config?.address ?: "Not set",
            modifier = Modifier.focusRequester(addressRow),
            onClick = {
                adding = false
                editingAddress = true
            },
        )
    }
    val savedHosts by actions.savedHosts.collectAsState(emptyList())
    if (!panelOpen && !LocalMainUserLock.current) {
        if (paired) SettingRow("Add another PC", "Keep the current pairing on this TV") {
            adding = true
            editingAddress = true
        }
        for (saved in savedHosts) {
            SettingRow("Switch to ${saved.displayName()}", saved.address) { actions.setAddress(saved.address) }
        }
    }
    if (editingAddress) {
        val close = {
            editingAddress = false
            refocusAddress = true
        }
        TextEntryPanel(
            title = "Gaming PC",
            initial = if (adding) "" else config?.address.orEmpty(),
            hint = ADDRESS_HINT,
            error = addressError,
            onSubmit = { text ->
                addressError = if (adding && text.isBlank()) INVALID_ADDRESS else gamingPcAddressError(text)
                if (addressError == null) {
                    actions.setAddress(text)
                    close()
                }
            },
            onClose = {
                addressError = null
                close()
            },
        )
    }

    val current = config
    if (current != null) {
        val hostName = current.displayName()
        when {
            panelOpen -> PairingPanel(pairing, actions.start, closePanel, cancelRow)
            paired -> InfoRow("Paired with $hostName")
            else -> SettingRow(
                title = "Pair this TV",
                modifier = Modifier.focusRequester(pairRow),
                onClick = actions.start,
            )
        }
        if (paired && !panelOpen) {
            SettingRow(
                title = "Forget pairing",
                modifier = Modifier.focusRequester(forgetRow),
                onClick = { confirmingForget = true },
            )
        }
        if (confirmingForget) {
            ForgetConfirm(
                hostName = hostName,
                onConfirm = {
                    confirmingForget = false
                    focusTarget = FocusTarget.PAIR
                    actions.forget()
                },
                onCancel = { confirmingForget = false },
            )
        }
    }
    val installed = remember(expanded) { actions.moonlightInstalled() }
    InfoRow(if (installed) "Moonlight: installed" else NOT_INSTALLED)
    current?.let { InfoRow(wakeOnLanLine(it)) }
}

@Composable
private fun PairingPanel(state: PairingState, retry: () -> Unit, onCancel: () -> Unit, cancelRow: FocusRequester) {
    when (state) {
        is PairingState.ShowPin -> PinPanel(state)
        is PairingState.Failed -> {
            InfoRow(state.message)
            SettingRow(title = "Try again", onClick = retry)
        }
        else -> InfoRow("Connecting...")
    }
    SettingRow(title = "Cancel", modifier = Modifier.focusRequester(cancelRow), onClick = onCancel)
}

@Composable
private fun PinPanel(state: PairingState.ShowPin) {
    Column(Modifier.padding(horizontal = 9.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            state.pin,
            color = LocalInk.current.text,
            fontSize = 48.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.em,
        )
        Text(pinPrompt(state.hostName), color = LocalInk.current.label, fontSize = 12.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun ForgetConfirm(hostName: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    ConfirmDialog(
        title = "Forget pairing?",
        prompt = forgetPrompt(hostName),
        confirmLabel = "Forget",
        onConfirm = onConfirm,
        onCancel = onCancel,
    )
}
