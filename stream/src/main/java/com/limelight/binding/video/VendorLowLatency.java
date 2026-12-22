package com.limelight.binding.video;

import android.media.MediaCodec;
import android.media.MediaFormat;

import com.limelight.LimeLog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Finds a decoder's own on/off switches for low latency mode, such as "vendor.example-dec-low-latency.enable". */
public final class VendorLowLatency {
    private static final Pattern SWITCH =
            Pattern.compile("vendor\\..*low[-_.]?latency.*\\.(enable|enabled|value)", Pattern.CASE_INSENSITIVE);

    private static final Map<String, List<String>> optionsByDecoder = new ConcurrentHashMap<>();

    private VendorLowLatency() {}

    public static boolean isSwitch(String parameter, int type) {
        return type == MediaFormat.TYPE_INTEGER && SWITCH.matcher(parameter).matches();
    }

    static List<String> optionsOf(String decoderName) {
        return optionsByDecoder.computeIfAbsent(decoderName, VendorLowLatency::askDecoder);
    }

    private static List<String> askDecoder(String decoderName) {
        MediaCodec codec = null;
        try {
            codec = MediaCodec.createByCodecName(decoderName);
            List<String> parameters = codec.getSupportedVendorParameters();
            LimeLog.info(decoderName + " vendor parameters: " + parameters);

            List<String> options = new ArrayList<>();
            for (String parameter : parameters) {
                MediaCodec.ParameterDescriptor descriptor = codec.getParameterDescriptor(parameter);
                if (descriptor != null && isSwitch(parameter, descriptor.getType())) {
                    options.add(parameter);
                }
            }
            return options;
        } catch (Exception e) {
            LimeLog.warning("Can't list the vendor parameters of " + decoderName + ": " + e);
            return Collections.emptyList();
        } finally {
            if (codec != null) {
                codec.release();
            }
        }
    }
}
