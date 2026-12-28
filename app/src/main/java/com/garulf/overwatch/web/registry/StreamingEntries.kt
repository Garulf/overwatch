package com.garulf.overwatch.web.registry

import com.garulf.overwatch.settings.ui.ADAPTIVE_REPAIR_DESCRIPTION
import com.garulf.overwatch.settings.ui.BITRATES
import com.garulf.overwatch.settings.ui.CODEC_DESCRIPTION
import com.garulf.overwatch.settings.ui.FOLLOW_TV_DESCRIPTION
import com.garulf.overwatch.settings.ui.HDR_DESCRIPTION
import com.garulf.overwatch.settings.ui.QUICK_RECOVERY_DESCRIPTION
import com.garulf.overwatch.settings.ui.RUMBLE_DESCRIPTION
import com.garulf.overwatch.settings.ui.TEN_BIT_DESCRIPTION
import com.garulf.overwatch.settings.ui.UNMARKED_TRAFFIC_DESCRIPTION
import com.garulf.overwatch.stream.StreamAudio
import com.garulf.overwatch.stream.StreamCodec
import com.garulf.overwatch.stream.StreamFrameRate
import com.garulf.overwatch.stream.StreamOptions
import com.garulf.overwatch.stream.StreamPacing
import com.garulf.overwatch.stream.StreamResolution
import com.garulf.overwatch.stream.bitrateLabel
import com.garulf.overwatch.stream.streamsTenBit
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val AUTOMATIC = "auto"

private fun EntryContext.changeStream(change: (StreamOptions) -> StreamOptions) =
    actions.moonlight.setStreaming { it.copy(options = change(it.options)) }

private fun optionCovers(field: String) = setOf("settings.streaming.options.$field")

private fun streamChoice(
    field: String,
    label: String,
    options: List<Kind.Option>,
    subtitle: String? = null,
    read: (StreamOptions) -> String,
    change: (StreamOptions, String) -> StreamOptions,
) = integration(
    id = "stream.$field",
    label = label,
    subtitle = subtitle,
    kind = Kind.Choice(options),
    covers = optionCovers(field),
    read = { ctx -> ctx.actions.moonlight.streaming.json { JsonPrimitive(read(it.options)) } },
    write = choiceWrite(options) { ctx, choice -> ctx.changeStream { change(it, choice) } },
)

private fun streamToggle(
    field: String,
    label: String,
    subtitle: String? = null,
    read: (StreamOptions) -> Boolean,
    change: (StreamOptions, Boolean) -> StreamOptions,
) = integration(
    id = "stream.$field",
    label = label,
    subtitle = subtitle,
    kind = Kind.Toggle,
    covers = optionCovers(field),
    read = { ctx -> ctx.actions.moonlight.streaming.json { JsonPrimitive(read(it.options)) } },
    write = toggleWrite { ctx, on -> ctx.changeStream { change(it, on) } },
)

private fun tenBitEntry() = integration(
    id = "stream.sdrTenBit",
    label = "10-bit color without HDR",
    subtitle = TEN_BIT_DESCRIPTION,
    kind = Kind.Toggle,
    covers = optionCovers("sdrTenBit") + "moonlight.tenBitCodecs",
    read = { ctx ->
        val moonlight = ctx.actions.moonlight
        combine(moonlight.streaming, flow { emit(moonlight.tenBitCodecs()) }) { streaming, codecs ->
            buildJsonObject {
                put("enabled", streaming.options.sdrTenBit)
                put("unsupported", !streaming.options.codec.streamsTenBit(codecs))
            }
        }
    },
    write = toggleWrite { ctx, on -> ctx.changeStream { it.copy(sdrTenBit = on) } },
)

internal fun streamingEntries(): List<SettingEntry> = listOf(
    streamChoice(
        "resolution", "Resolution", enumOptions<StreamResolution> { it.label },
        read = { it.resolution.name },
        change = { options, pick -> options.copy(resolution = StreamResolution.valueOf(pick)) },
    ),
    streamChoice(
        "frameRate", "Frame rate", enumOptions<StreamFrameRate> { it.label },
        read = { it.frameRate.name },
        change = { options, pick -> options.copy(frameRate = StreamFrameRate.valueOf(pick)) },
    ),
    streamChoice(
        "bitrateKbps", "Bitrate", BITRATES.map { Kind.Option(it?.toString() ?: AUTOMATIC, bitrateLabel(it)) },
        read = { it.bitrateKbps?.toString() ?: AUTOMATIC },
        change = { options, pick -> options.copy(bitrateKbps = pick.toIntOrNull()) },
    ),
    streamChoice(
        "codec", "Video codec", enumOptions<StreamCodec> { it.label }, CODEC_DESCRIPTION,
        read = { it.codec.name },
        change = { options, pick -> options.copy(codec = StreamCodec.valueOf(pick)) },
    ),
    streamToggle("hdr", "HDR", HDR_DESCRIPTION, { it.hdr }) { options, on -> options.copy(hdr = on) },
    tenBitEntry(),
    streamChoice(
        "audio", "Audio", enumOptions<StreamAudio> { it.label },
        read = { it.audio.name },
        change = { options, pick -> options.copy(audio = StreamAudio.valueOf(pick)) },
    ),
    streamChoice(
        "pacing", "Frame pacing", enumOptions<StreamPacing> { it.label },
        read = { it.pacing.name },
        change = { options, pick -> options.copy(pacing = StreamPacing.valueOf(pick)) },
    ),
    streamToggle("followTv", "Match frames to the TV", FOLLOW_TV_DESCRIPTION, { it.followTv }) { options, on ->
        options.copy(followTv = on)
    },
    streamToggle("adaptiveRepair", "Adaptive error correction", ADAPTIVE_REPAIR_DESCRIPTION, { it.adaptiveRepair }) { options, on ->
        options.copy(adaptiveRepair = on)
    },
    streamToggle("unmarkedTraffic", "Ordinary Wi-Fi priority", UNMARKED_TRAFFIC_DESCRIPTION, { it.unmarkedTraffic }) { options, on ->
        options.copy(unmarkedTraffic = on)
    },
    streamToggle("quickRecovery", "Quick loss recovery", QUICK_RECOVERY_DESCRIPTION, { it.quickRecovery }) { options, on ->
        options.copy(quickRecovery = on)
    },
    streamToggle("rumble", "Controller rumble", RUMBLE_DESCRIPTION, { it.rumble }) { options, on -> options.copy(rumble = on) },
    streamToggle("showStats", "Show stream stats", read = { it.showStats }) { options, on -> options.copy(showStats = on) },
)
