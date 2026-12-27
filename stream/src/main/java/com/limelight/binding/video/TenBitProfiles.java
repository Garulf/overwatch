package com.limelight.binding.video;

import android.media.MediaCodecInfo.CodecProfileLevel;

/** The decoder profiles that take 10-bit video, with or without HDR. */
public final class TenBitProfiles {
    private TenBitProfiles() {}

    public static boolean isHevc(int profile) {
        return profile == CodecProfileLevel.HEVCProfileMain10 ||
                profile == CodecProfileLevel.HEVCProfileMain10HDR10 ||
                profile == CodecProfileLevel.HEVCProfileMain10HDR10Plus;
    }

    public static boolean isAv1(int profile) {
        return profile == CodecProfileLevel.AV1ProfileMain10 ||
                profile == CodecProfileLevel.AV1ProfileMain10HDR10 ||
                profile == CodecProfileLevel.AV1ProfileMain10HDR10Plus;
    }
}
