package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.garulf.overwatch.stream.BITRATE_CHOICES_KBPS
import com.garulf.overwatch.stream.StreamAudio
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.stream.StreamCodec
import com.garulf.overwatch.stream.StreamFrameRate
import com.garulf.overwatch.stream.StreamOptions
import com.garulf.overwatch.stream.StreamPacing
import com.garulf.overwatch.stream.StreamResolution
import com.garulf.overwatch.stream.StreamingSettings
import com.garulf.overwatch.stream.bitrateLabel
import com.garulf.overwatch.stream.streamsTenBit

internal const val STREAM_CLIENT_LABEL = "Stream games with"
private const val STREAM_CLIENT_DESCRIPTION =
    "Overwatch streams PC games itself. Moonlight app hands each game to Moonlight, which must be installed and paired."
internal const val HDR_DESCRIPTION = "Used only when the TV and your PC both support HDR10."
internal const val CODEC_DESCRIPTION =
    "Automatic uses HEVC when this TV and your PC support it, and H.264 otherwise. It never uses AV1, so pick that yourself."
internal const val RUMBLE_DESCRIPTION =
    "A bug in Android 14 can restart the TV while a controller rumbles. Turn this off if streams keep crashing."
internal const val QUICK_RECOVERY_DESCRIPTION =
    "Repairs the picture after lost frames without a full refresh. Turn this off if the picture lags or breaks up."
internal const val FOLLOW_TV_DESCRIPTION =
    "Your PC finishes each frame just before the TV shows it. Needs Moonshine 0.23 or later and Android 13 or later."
internal const val ADAPTIVE_REPAIR_DESCRIPTION =
    "Sends more repair data while packets get lost, which makes the picture softer, and very little on clean Wi-Fi. Needs Moonshine 0.23 or later."
internal const val TEN_BIT_DESCRIPTION =
    "Can make skies and dark gradients smoother when HDR is off. Needs a Moonshine version that offers it. Quit a running game before you change this."
internal const val UNMARKED_TRAFFIC_DESCRIPTION =
    "Streams use the Wi-Fi priority meant for video. Some routers lose more packets that way, so turn this on to compare."
internal val BITRATES: List<Int?> = listOf(null) + BITRATE_CHOICES_KBPS

@Composable
internal fun StreamingIntegration(actions: MoonlightActions) {
    val streaming by actions.streaming.collectAsState(StreamingSettings())
    val initiallyExpanded = expandSetting("Game streaming")
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    if (LocalMainUserLock.current) {
        InfoRow("Game streaming", SET_ON_MAIN_USER)
        return
    }
    SettingRow(
        title = "Game streaming",
        subtitle = "${STREAM_CLIENT_LABEL}: ${streaming.client.label}",
        onClick = { expanded = !expanded },
    )
    if (expanded) StreamingRows(streaming, actions)
}

@Composable
private fun StreamingRows(streaming: StreamingSettings, actions: MoonlightActions) {
    val options = streaming.options
    val change: ((StreamOptions) -> StreamOptions) -> Unit = { edit ->
        actions.setStreaming { it.copy(options = edit(it.options)) }
    }
    ValueRow(
        title = STREAM_CLIENT_LABEL,
        subtitle = STREAM_CLIENT_DESCRIPTION,
        options = StreamClient.entries,
        current = streaming.client,
        label = { it.label },
        onPick = { client -> actions.setStreaming { it.copy(client = client) } },
    )
    if (streaming.client != StreamClient.OVERWATCH) return
    val tenBitCodecs by produceState(emptySet<StreamCodec>()) { value = actions.tenBitCodecs() }
    ValueRow("Resolution", StreamResolution.entries, options.resolution, { it.label }, { pick -> change { it.copy(resolution = pick) } })
    ValueRow("Frame rate", StreamFrameRate.entries, options.frameRate, { it.label }, { pick -> change { it.copy(frameRate = pick) } })
    ValueRow("Bitrate", BITRATES, options.bitrateKbps, ::bitrateLabel, { pick -> change { it.copy(bitrateKbps = pick) } })
    ValueRow(
        title = "Video codec",
        subtitle = CODEC_DESCRIPTION,
        options = StreamCodec.entries,
        current = options.codec,
        label = { it.label },
        onPick = { pick -> change { it.copy(codec = pick) } },
    )
    ToggleRow(title = "HDR", subtitle = HDR_DESCRIPTION, on = options.hdr) { on ->
        change { it.copy(hdr = on) }
    }
    if (options.codec.streamsTenBit(tenBitCodecs)) {
        ToggleRow(title = "10-bit color without HDR", subtitle = TEN_BIT_DESCRIPTION, on = options.sdrTenBit) { on ->
            change { it.copy(sdrTenBit = on) }
        }
    }
    ValueRow("Audio", StreamAudio.entries, options.audio, { it.label }, { pick -> change { it.copy(audio = pick) } })
    ValueRow("Frame pacing", StreamPacing.entries, options.pacing, { it.label }, { pick -> change { it.copy(pacing = pick) } })
    ToggleRow(title = "Match frames to the TV", subtitle = FOLLOW_TV_DESCRIPTION, on = options.followTv) { on ->
        change { it.copy(followTv = on) }
    }
    ToggleRow(title = "Adaptive error correction", subtitle = ADAPTIVE_REPAIR_DESCRIPTION, on = options.adaptiveRepair) { on ->
        change { it.copy(adaptiveRepair = on) }
    }
    ToggleRow(title = "Ordinary Wi-Fi priority", subtitle = UNMARKED_TRAFFIC_DESCRIPTION, on = options.unmarkedTraffic) { on ->
        change { it.copy(unmarkedTraffic = on) }
    }
    ToggleRow(title = "Quick loss recovery", subtitle = QUICK_RECOVERY_DESCRIPTION, on = options.quickRecovery) { on ->
        change { it.copy(quickRecovery = on) }
    }
    ToggleRow(title = "Controller rumble", subtitle = RUMBLE_DESCRIPTION, on = options.rumble) { on ->
        change { it.copy(rumble = on) }
    }
    ToggleRow(title = "Show stream stats", on = options.showStats) { on -> change { it.copy(showStats = on) } }
}
