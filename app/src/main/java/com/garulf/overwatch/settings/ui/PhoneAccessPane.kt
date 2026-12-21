package com.garulf.overwatch.settings.ui

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.share.qrBitmap
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.web.PhoneAccessAddress
import com.garulf.overwatch.web.PhoneAccessStatus
import com.garulf.overwatch.web.pairing.PairedPhone
import com.garulf.overwatch.web.pairing.PairingOffer
import com.garulf.overwatch.web.pairing.PhonePairings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val TAG = "PhoneAccess"
private const val QR_SIZE_DP = 150
private const val QR_GAP_DP = 21
private const val TICK_MS = 1_000L
private const val SECOND_MS = 1_000L
private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS
private const val SEPARATOR = " · "
private val PAIRED_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

class PhoneAccessControls(
    val pairings: PhonePairings,
    val status: StateFlow<PhoneAccessStatus>,
    val applyRunRule: (rowOpen: Boolean) -> Unit,
)

internal val LocalPhoneAccess = staticCompositionLocalOf<PhoneAccessControls?> { null }

@Composable
internal fun PhoneAccessRow() {
    val controls = LocalPhoneAccess.current ?: return
    var open by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    val enabled by controls.pairings.enabled.collectAsState(initial = null)
    LaunchedEffect(refocus) {
        if (!refocus) return@LaunchedEffect
        withFrameNanos {}
        row.requestFocusIfAttached()
        refocus = false
    }
    SettingRow(
        title = "Phone access",
        subtitle = "Browse, play and control this TV from a phone or computer",
        value = when (enabled) {
            true -> "On"
            false -> "Off"
            null -> null
        },
        onClick = { open = !open },
        modifier = Modifier.focusRequester(row),
    )
    if (open) {
        BackHandler {
            open = false
            refocus = true
        }
        val status by controls.status.collectAsState()
        PhoneAccessPane(controls.pairings, status, controls.applyRunRule)
    }
}

@Composable
internal fun PhoneAccessPane(
    pairings: PhonePairings,
    status: PhoneAccessStatus,
    applyRunRule: (rowOpen: Boolean) -> Unit,
    clock: () -> Long = System::currentTimeMillis,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val enabled by pairings.enabled.collectAsState(initial = null)
    val phones by pairings.phones.collectAsState(initial = emptyList())
    val offer by pairings.currentOffer.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmForgetAll by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<PairedPhone?>(null) }
    var started by remember { mutableStateOf(false) }
    val now by produceState(clock()) {
        while (true) {
            delay(TICK_MS)
            value = clock()
        }
    }
    LifecycleStartEffect(pairings) {
        started = true
        pairings.offer()
        applyRunRule(true)
        onStopOrDispose {
            started = false
            pairings.clearOffer()
            applyRunRule(false)
        }
    }
    LaunchedEffect(offer, now) {
        val current = offer ?: return@LaunchedEffect
        if (now >= current.expiresAt) pairings.offer()
    }
    fun change(edit: suspend () -> Unit) {
        scope.launch {
            try {
                edit()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Changing phone access failed", e)
            }
            applyRunRule(started)
        }
    }

    ToggleRow(
        title = "Phone access",
        subtitle = "Lets paired browsers open apps, play titles and change settings",
        on = enabled == true,
        onToggle = { on -> change { pairings.setEnabled(on) } },
    )
    if (enabled == true) {
        when (status) {
            is PhoneAccessStatus.Running -> PairingCode(status.address, offer, now, onNewCode = { pairings.offer() })
            else -> InfoRow(status.message)
        }
    }
    SectionHeader("Paired phones")
    if (phones.isEmpty()) InfoRow("No phones paired yet")
    phones.forEach { phone ->
        SettingRow(
            title = phone.name,
            subtitle = phoneLine(phone, now, zone),
            value = "Forget",
            onClick = { forgetting = phone },
        )
    }
    if (phones.isNotEmpty()) SettingRow(title = "Forget all phones", onClick = { confirmForgetAll = true })
    forgetting?.let { phone ->
        ConfirmDialog(
            title = "Forget ${phone.name}?",
            prompt = "This phone will need a new code from this TV to change settings again.",
            confirmLabel = "Forget",
            onConfirm = {
                forgetting = null
                change { pairings.forget(phone.id) }
            },
            onCancel = { forgetting = null },
        )
    }
    if (confirmForgetAll) {
        ConfirmDialog(
            title = "Forget all phones?",
            prompt = "Each phone will need a new code from this TV to change settings again.",
            confirmLabel = "Forget all",
            onConfirm = {
                confirmForgetAll = false
                change { pairings.forgetAll() }
            },
            onCancel = { confirmForgetAll = false },
        )
    }
}

@Composable
private fun PairingCode(address: PhoneAccessAddress, offer: PairingOffer?, now: Long, onNewCode: () -> Unit) {
    Row(
        Modifier.padding(top = 9.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(QR_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            DialogText("Open this address on your phone or computer, or scan the code.")
            Text(address.url, color = OverwatchColors.Text, fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
            if (offer != null) {
                Text(offer.code, color = LocalAccent.current, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                Text(expiresLine(offer.expiresAt, now), color = OverwatchColors.MenuIdle, fontSize = 9.sp, lineHeight = 12.sp)
            }
        }
        if (offer != null) PairQr("${address.url}/pair#${offer.code}")
    }
    if (offer == null) SettingRow(title = "Show a new code", onClick = onNewCode)
}

@Composable
private fun PairQr(url: String) {
    val px = with(LocalDensity.current) { QR_SIZE_DP.dp.roundToPx() }
    val bitmap: ImageBitmap = remember(url, px) { qrBitmap(url, px) }
    Image(bitmap, contentDescription = "QR code for $url", modifier = Modifier.size(QR_SIZE_DP.dp))
}

internal fun expiresLine(expiresAt: Long, now: Long): String {
    val seconds = ((expiresAt - now).coerceAtLeast(0) + SECOND_MS - 1) / SECOND_MS
    return "Expires in %d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
}

internal fun phoneLine(phone: PairedPhone, now: Long, zone: ZoneId): String =
    "Paired ${PAIRED_DATE.format(Instant.ofEpochMilli(phone.pairedAt).atZone(zone))}" +
        SEPARATOR + "Last used ${ago(now - phone.lastSeen)}"

private fun ago(elapsed: Long): String = when {
    elapsed < MINUTE_MS -> "just now"
    elapsed < HOUR_MS -> "${elapsed / MINUTE_MS} min ago"
    elapsed < DAY_MS -> "${elapsed / HOUR_MS} h ago"
    elapsed < 2 * DAY_MS -> "yesterday"
    else -> "${elapsed / DAY_MS} days ago"
}
