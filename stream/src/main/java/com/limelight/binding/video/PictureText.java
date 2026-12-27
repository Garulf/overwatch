package com.limelight.binding.video;

import android.media.MediaFormat;

import com.limelight.nvstream.jni.MoonBridge;

/** What the stats say about the picture itself. */
final class PictureText {
    private PictureText() {}

    /** The received total also holds repair data, packet headers and frames that were lost. */
    static String rates(VideoStats stats, float seconds) {
        return String.format("Picture: %.1f Mbps of %.1f Mbps received",
                mbps(stats.pictureBytes, seconds), mbps(stats.receivedBytes, seconds));
    }

    /** Takes the decoder's MediaFormat.KEY_COLOR_TRANSFER, or 0 if it reports none. */
    static String format(int videoFormat, int transfer, boolean pcSaysHdr) {
        String depth = (videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0 ? "10 bit" : "8 bit";
        return codec(videoFormat) + " " + depth + " " + (isHdr(transfer, pcSaysHdr) ? "HDR" : "SDR");
    }

    private static boolean isHdr(int transfer, boolean pcSaysHdr) {
        if (transfer == 0) {
            return pcSaysHdr;
        }
        return transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG;
    }

    private static String codec(int videoFormat) {
        if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
            return "HEVC";
        }
        return (videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0 ? "AV1" : "H.264";
    }

    private static float mbps(long bytes, float seconds) {
        return seconds > 0 ? bytes * 8 / seconds / 1_000_000 : 0;
    }
}
