package com.garulf.overwatch.stream

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import com.limelight.binding.video.TenBitProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The codecs this TV decodes in 10 bits. Asking Android takes too long for the main thread. */
suspend fun tenBitCodecs(): Set<StreamCodec> = withContext(Dispatchers.Default) {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder && it.isHardwareAccelerated }
    buildSet {
        if (decoders.any { it.hasProfile(MediaFormat.MIMETYPE_VIDEO_HEVC, TenBitProfiles::isHevc) }) add(StreamCodec.HEVC)
        if (decoders.any { it.hasProfile(MediaFormat.MIMETYPE_VIDEO_AV1, TenBitProfiles::isAv1) }) add(StreamCodec.AV1)
    }
}

private fun MediaCodecInfo.hasProfile(type: String, wanted: (Int) -> Boolean): Boolean {
    val supported = supportedTypes.firstOrNull { it.equals(type, ignoreCase = true) } ?: return false
    return getCapabilitiesForType(supported).profileLevels.any { wanted(it.profile) }
}
