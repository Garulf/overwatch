package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.ShareSession
import com.garulf.overwatch.backup.share.ShareStatus
import com.garulf.overwatch.backup.share.newShareCode
import com.garulf.overwatch.backup.share.qrBitmap
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelParse
import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.youtube.parseChannelList
import java.security.SecureRandom
import kotlin.random.asKotlinRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val NO_NETWORK_MESSAGE = "Connect the TV to your network to share."
const val SHARE_WINDOW_MS = 10 * 60 * 1000L
private const val QR_SIZE_DP = 180

data class ShareIdentity(val serviceName: String, val deviceId: String)

data class ShareActions(
    val lanIp: () -> String?,
    val exportText: suspend (includeSecrets: Boolean) -> String,
    val fileName: () -> String,
    val preview: suspend (String) -> DecodeResult,
    val import: suspend (DecodeResult) -> ImportResult,
    val showMessage: (String) -> Unit,
    val addChannels: suspend (List<ChannelSeed>) -> AddResult = { AddResult(0, 0, 0) },
    val advertiser: ShareAdvertiser = ShareAdvertiser.None,
    val identity: suspend () -> ShareIdentity = { ShareIdentity("", "") },
    val parseChannels: suspend (String) -> ChannelParse = { text -> withContext(Dispatchers.Default) { parseChannelList(text) } },
) {
    companion object {
        val Unavailable = ShareActions(
            lanIp = { null },
            exportText = { "" },
            fileName = { "" },
            preview = { DecodeResult.Invalid("unavailable") },
            import = { ImportResult.Invalid("unavailable") },
            showMessage = {},
        )
    }
}

@Composable
fun ShareOverNetworkScreen(
    actions: ShareActions,
    includeSecrets: Boolean,
    onClose: () -> Unit,
    windowMs: Long = SHARE_WINDOW_MS,
    code: String = remember { newShareCode(SecureRandom().asKotlinRandom()) },
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val ip = remember { actions.lanIp() }
        val identity by produceState<ShareIdentity?>(null) { value = actions.identity() }
        val session = remember(ip, identity) {
            val resolved = identity
            if (ip == null || resolved == null) null else ShareSession(
                code, ip, { actions.exportText(includeSecrets) }, actions.fileName,
                advertiser = actions.advertiser, serviceName = resolved.serviceName, deviceId = resolved.deviceId,
            )
        }
        if (ip == null) {
            ShareLayout { Text(NO_NETWORK_MESSAGE, color = OverwatchColors.Text, fontSize = 16.sp) }
            return@Dialog
        }
        if (session == null) return@Dialog
        SharingContent(session, actions, windowMs)
    }
}

@Composable
private fun SharingContent(session: ShareSession, actions: ShareActions, windowMs: Long) {
    var bindFailed by remember(session) { mutableStateOf(false) }
    DisposableEffect(session) {
        bindFailed = !session.start()
        onDispose { session.stop() }
    }
    LaunchedEffect(session) {
        delay(windowMs)
        session.stop()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.stop() }

    if (bindFailed) {
        ShareLayout { Text(NO_NETWORK_MESSAGE, color = OverwatchColors.Text, fontSize = 16.sp) }
        return
    }
    ShareLayout {
        val url = session.url
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Share over network", color = OverwatchColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (url != null) {
                    Text("On a phone or computer on this network, open", color = OverwatchColors.Soft, fontSize = 11.sp)
                    Text(url, color = OverwatchColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("and enter the code", color = OverwatchColors.Soft, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                    Text(session.code, color = OverwatchColors.AccentLight, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                }
                Text(session.status.label, color = statusColor(session.status), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                session.lastResult?.let { Text(it, color = OverwatchColors.Text, fontSize = 12.sp) }
                Text("Back stops sharing.", color = OverwatchColors.Dim, fontSize = 9.sp)
            }
            if (url != null) QrImage(url)
        }
    }

    PendingUploadDialogs(session, actions)
}

/** One dialog at a time: a pending backup upload holds back the channel list until it is answered. */
@Composable
internal fun PendingUploadDialogs(session: ShareSession, actions: ShareActions) {
    val scope = rememberCoroutineScope()
    val uploaded = session.uploadedText
    val decoded by produceState<Pair<String, DecodeResult>?>(null, uploaded) {
        value = uploaded?.let { text -> text to actions.preview(text) }
    }
    val ready = decoded?.takeIf { it.first == uploaded }
    if (uploaded != null && ready != null) {
        ImportConfirmDialog(
            preview = ready.second,
            onImport = {
                session.clearUpload()
                scope.launch { applyUpload(session, actions, ready.second) }
            },
            onCancel = session::clearUpload,
        )
    }

    val uploadedChannels = session.uploadedChannels
    val parsed by produceState<Pair<String, ChannelParse>?>(null, uploadedChannels) {
        value = uploadedChannels?.let { text -> text to actions.parseChannels(text) }
    }
    val channelsReady = parsed?.takeIf { it.first == uploadedChannels }
    if (uploaded == null && uploadedChannels != null && channelsReady != null) {
        ChannelImportDialog(
            parse = channelsReady.second,
            onAdd = {
                session.clearChannels()
                scope.launch { applyChannels(session, actions, channelsReady.second.seeds) }
            },
            onCancel = session::clearChannels,
        )
    }
}

private suspend fun applyChannels(session: ShareSession, actions: ShareActions, seeds: List<ChannelSeed>) {
    val message = try {
        channelAddMessage(actions.addChannels(seeds))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Couldn't add those channels"
    }
    session.report(message)
    actions.showMessage(message)
}

private suspend fun applyUpload(session: ShareSession, actions: ShareActions, decoded: DecodeResult) {
    val message = try {
        importResultMessage(actions.import(decoded))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Couldn't import that file"
    }
    session.report(message)
    actions.showMessage(message)
}

private fun statusColor(status: ShareStatus) =
    if (status == ShareStatus.STOPPED) OverwatchColors.Muted else OverwatchColors.StatGreen

@Composable
private fun ShareLayout(content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
    Box(
        Modifier.fillMaxSize().background(OverwatchColors.Background).focusRequester(focus).focusable(),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun QrImage(url: String) {
    val px = with(LocalDensity.current) { QR_SIZE_DP.dp.roundToPx() }
    val bitmap: ImageBitmap = remember(url, px) { qrBitmap(url, px) }
    Image(bitmap, contentDescription = "QR code for $url", modifier = Modifier.size(QR_SIZE_DP.dp))
}
