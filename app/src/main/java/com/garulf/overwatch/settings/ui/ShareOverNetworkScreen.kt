package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.ShareSession
import com.garulf.overwatch.backup.share.ShareStatus
import com.garulf.overwatch.backup.share.newShareCode
import com.garulf.overwatch.backup.share.qrBitmap
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.onPage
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
private const val QR_GAP_DP = 21

data class ShareIdentity(val serviceName: String, val deviceId: String)

data class ShareActions(
    val lanIp: () -> String?,
    val exportText: suspend (includeSecrets: Boolean) -> String,
    val fileName: () -> String,
    val preview: suspend (String) -> DecodeResult,
    val import: suspend (RestoreRequest) -> ImportResult,
    val showMessage: (String) -> Unit,
    val channelImportRefusal: suspend () -> String? = { null },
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
    val ip = remember { actions.lanIp() }
    val identity by produceState<ShareIdentity?>(null) { value = actions.identity() }
    val session = remember(ip, identity) {
        val resolved = identity
        if (ip == null || resolved == null) null else ShareSession(
            code, ip, { actions.exportText(includeSecrets) }, actions.fileName,
            advertiser = actions.advertiser, serviceName = resolved.serviceName, deviceId = resolved.deviceId,
        )
    }
    val bindFailed = bindFailedWhileSharing(session, windowMs)
    ShareFrame(onClose) {
        when {
            ip == null || bindFailed -> DialogText(NO_NETWORK_MESSAGE, last = true)
            session == null -> Unit
            else -> SharingDetails(session)
        }
    }
    if (session != null && !bindFailed) PendingUploadDialogs(session, actions)
}

@Composable
private fun bindFailedWhileSharing(session: ShareSession?, windowMs: Long): Boolean {
    var bindFailed by remember(session) { mutableStateOf(false) }
    if (session != null) {
        DisposableEffect(session) {
            bindFailed = !session.start()
            onDispose { session.stop() }
        }
        LaunchedEffect(session) {
            delay(windowMs)
            session.stop()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session?.stop() }
    return bindFailed
}

@Composable
private fun SharingDetails(session: ShareSession) {
    val url = session.url
    Row(horizontalArrangement = Arrangement.spacedBy(QR_GAP_DP.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (url != null) {
                DialogText("On a phone or computer on this network, open")
                Text(url, color = LocalInk.current.text, fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                Text("and enter the code", color = LocalInk.current.label, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Text(session.code, color = LocalAccent.current, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            }
            Text(session.status.label, color = statusColor(session.status), fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 10.dp))
            session.lastResult?.let { Text(it, color = LocalInk.current.label, fontSize = 12.sp, lineHeight = 15.sp) }
            Text("Back stops sharing.", color = LocalInk.current.idle, fontSize = 9.sp, lineHeight = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        if (url != null) QrImage(url)
    }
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
            onImport = { request ->
                session.clearUpload()
                scope.launch { applyUpload(session, actions, request) }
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
        actions.channelImportRefusal() ?: channelAddMessage(actions.addChannels(seeds))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Couldn't add those channels"
    }
    session.report(message)
    actions.showMessage(message)
}

private suspend fun applyUpload(session: ShareSession, actions: ShareActions, request: RestoreRequest) {
    val message = try {
        importResultMessage(actions.import(request))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Couldn't import that file"
    }
    session.report(message)
    actions.showMessage(message)
}

@Composable
private fun statusColor(status: ShareStatus) =
    if (status == ShareStatus.STOPPED) LocalInk.current.idle else OverwatchColors.StatGreen.onPage()

private val ShareFooterHints = listOf(FooterHint.hidden(FooterButton.Ok), FooterHint.back("Back"))

@Composable
private fun ShareFrame(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SettingsDialogFrame(
        title = "Share over network",
        onDismiss = onClose,
        footerHints = ShareFooterHints,
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
        Column(Modifier.focusRequester(focus).focusable(), content = content)
    }
}

@Composable
private fun QrImage(url: String) {
    val px = with(LocalDensity.current) { QR_SIZE_DP.dp.roundToPx() }
    val bitmap: ImageBitmap = remember(url, px) { qrBitmap(url, px) }
    Image(bitmap, contentDescription = "QR code for $url", modifier = Modifier.size(QR_SIZE_DP.dp))
}
