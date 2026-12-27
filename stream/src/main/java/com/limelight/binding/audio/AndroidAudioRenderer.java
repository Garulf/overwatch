package com.limelight.binding.audio;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.audiofx.AudioEffect;
import android.os.Build;

import com.limelight.LimeLog;
import com.limelight.binding.audio.AudioLagPolicy.Playback;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.jni.MoonBridge;

public class AndroidAudioRenderer implements AudioRenderer {

    private static final long SKIP_LOG_INTERVAL_MS = 10_000;

    private final Context context;
    private final boolean enableAudioFx;

    private final AudioLagPolicy lagPolicy = new AudioLagPolicy();
    private final RecoveringTrack output = new RecoveringTrack(this::openTrack);
    private SpeedChanger speedChanger;

    private int channelConfig;
    private int sampleRate;
    private int bytesPerFrame;
    private int samplesPerFrame;
    private int audioSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE;

    private int skippedPackets;
    private long nextSkipLogMs = Long.MIN_VALUE;

    public AndroidAudioRenderer(Context context, boolean enableAudioFx) {
        this.context = context;
        this.enableAudioFx = enableAudioFx;
    }

    private AudioTrack createAudioTrack(int bufferSize, boolean lowLatency) {
        AudioAttributes.Builder attributesBuilder = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME);
        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelConfig)
                .build();

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Use FLAG_LOW_LATENCY on L through N
            if (lowLatency) {
                attributesBuilder.setFlags(AudioAttributes.FLAG_LOW_LATENCY);
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioTrack.Builder trackBuilder = new AudioTrack.Builder()
                    .setAudioFormat(format)
                    .setAudioAttributes(attributesBuilder.build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setSessionId(audioSessionId)
                    .setBufferSizeInBytes(bufferSize);

            // Use PERFORMANCE_MODE_LOW_LATENCY on O and later
            if (lowLatency) {
                trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
            }

            return trackBuilder.build();
        }
        else {
            return new AudioTrack(attributesBuilder.build(),
                    format,
                    bufferSize,
                    AudioTrack.MODE_STREAM,
                    audioSessionId);
        }
    }

    @Override
    public int setup(MoonBridge.AudioConfiguration audioConfiguration, int sampleRate, int samplesPerFrame) {
        switch (audioConfiguration.channelCount)
        {
            case 2:
                channelConfig = AudioFormat.CHANNEL_OUT_STEREO;
                break;
            case 4:
                channelConfig = AudioFormat.CHANNEL_OUT_QUAD;
                break;
            case 6:
                channelConfig = AudioFormat.CHANNEL_OUT_5POINT1;
                break;
            case 8:
                // AudioFormat.CHANNEL_OUT_7POINT1_SURROUND isn't available until Android 6.0,
                // yet the CHANNEL_OUT_SIDE_LEFT and CHANNEL_OUT_SIDE_RIGHT constants were added
                // in 5.0, so just hardcode the constant so we can work on Lollipop.
                channelConfig = 0x000018fc; // AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
                break;
            default:
                LimeLog.severe("Decoder returned unhandled channel count");
                return -1;
        }

        LimeLog.info("Audio channel config: "+String.format("0x%X", channelConfig));

        this.sampleRate = sampleRate;
        this.samplesPerFrame = samplesPerFrame;
        this.bytesPerFrame = audioConfiguration.channelCount * samplesPerFrame * 2;

        speedChanger = new SpeedChanger(audioConfiguration.channelCount, samplesPerFrame);

        if (!output.open()) {
            // Couldn't create any audio track for playback
            return -2;
        }

        return 0;
    }

    private RecoveringTrack.Track openTrack() {
        AudioTrack track = createPlayingTrack();
        if (track == null) {
            return null;
        }

        if (enableAudioFx) {
            // A replacement track has to stay in the session that the audio effects are attached to
            audioSessionId = track.getAudioSessionId();
        }
        return new PlatformTrack(track, samplesPerFrame);
    }

    private AudioTrack createPlayingTrack() {
        // We're not supposed to request less than the minimum
        // buffer size for our buffer, but it appears that we can
        // do this on many devices and it lowers audio latency.
        // We'll try the small buffer size first and if it fails,
        // use the recommended larger buffer size.

        for (int i = 0; i < 4; i++) {
            boolean lowLatency;
            int bufferSize;

            // We will try:
            // 1) Small buffer, low latency mode
            // 2) Large buffer, low latency mode
            // 3) Small buffer, standard mode
            // 4) Large buffer, standard mode

            switch (i) {
                case 0:
                case 1:
                    lowLatency = true;
                    break;
                case 2:
                case 3:
                    lowLatency = false;
                    break;
                default:
                    // Unreachable
                    throw new IllegalStateException();
            }

            switch (i) {
                case 0:
                case 2:
                    bufferSize = bytesPerFrame * 2;
                    break;

                case 1:
                case 3:
                    // Try the larger buffer size
                    bufferSize = Math.max(AudioTrack.getMinBufferSize(sampleRate,
                            channelConfig,
                            AudioFormat.ENCODING_PCM_16BIT),
                            bytesPerFrame * 2);

                    // Round to next frame
                    bufferSize = (((bufferSize + (bytesPerFrame - 1)) / bytesPerFrame) * bytesPerFrame);
                    break;
                default:
                    // Unreachable
                    throw new IllegalStateException();
            }

            // Skip low latency options if hardware sample rate doesn't match the content
            if (AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) != sampleRate && lowLatency) {
                continue;
            }

            // Skip low latency options when using audio effects, since low latency mode
            // precludes the use of the audio effect pipeline (as of Android 13).
            if (enableAudioFx && lowLatency) {
                continue;
            }

            AudioTrack track = null;
            try {
                // Leave Android's larger buffers alone if it won't use the requested low-latency size.
                track = createAudioTrack(lowLatency ? bufferSize + bytesPerFrame : bufferSize, lowLatency);
                int requestedFrames = bufferSize / bytesPerFrame * samplesPerFrame;
                if (lowLatency && track.getPerformanceMode() == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY &&
                        track.getBufferSizeInFrames() == requestedFrames + samplesPerFrame) {
                    track.setBufferSizeInFrames(requestedFrames);
                }
                track.play();

                // Successfully created working AudioTrack. We're done here.
                LimeLog.info("Audio track: " + track.getBufferSizeInFrames() + " frames, mode " + track.getPerformanceMode());
                return track;
            } catch (Exception e) {
                // Try to release the AudioTrack if we got far enough
                e.printStackTrace();
                try {
                    if (track != null) {
                        track.release();
                    }
                } catch (Exception ignored) {}
            }
        }

        return null;
    }

    @Override
    public void playDecodedAudio(short[] audioData) {
        int pendingMs = MoonBridge.getPendingAudioDuration();
        long nowMs = System.nanoTime() / 1_000_000;

        Playback playback = lagPolicy.next(pendingMs, nowMs);
        if (playback == Playback.SKIP) {
            logSkip(pendingMs, nowMs);
            return;
        }

        // This will block until the write is completed. That can cause a backlog
        // of pending audio data, which the lag policy keeps bounded.
        int count = speedChanger.play(audioData, playback == Playback.FASTER);
        output.write(speedChanger.output(), count, nowMs);
    }

    private void logSkip(int pendingMs, long nowMs) {
        skippedPackets++;
        if (nowMs < nextSkipLogMs) {
            return;
        }

        LimeLog.info("Too much pending audio data: " + pendingMs + " ms, packets skipped so far: " + skippedPackets);
        nextSkipLogMs = nowMs + SKIP_LOG_INTERVAL_MS;
    }

    @Override
    public void start() {
        if (enableAudioFx) {
            // Open an audio effect control session to allow equalizers to apply audio effects
            Intent i = new Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId);
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
            i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_GAME);
            context.sendBroadcast(i);
        }
    }

    @Override
    public void stop() {
        output.stopRecovering();

        if (enableAudioFx) {
            // Close our audio effect control session when we're stopping
            Intent i = new Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId);
            i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
            context.sendBroadcast(i);
        }
    }

    @Override
    public void cleanup() {
        output.close();
    }

    public String stats() {
        return output.stats();
    }

    private static class PlatformTrack implements RecoveringTrack.Track {
        private final AudioTrack track;
        private final int samplesPerPacket;

        PlatformTrack(AudioTrack track, int samplesPerPacket) {
            this.track = track;
            this.samplesPerPacket = samplesPerPacket;
        }

        @Override
        public int write(short[] samples, int count) {
            return track.write(samples, 0, count);
        }

        @Override
        public int underruns() {
            return track.getUnderrunCount();
        }

        @Override
        public void addPacketOfBuffering() {
            track.setBufferSizeInFrames(track.getBufferSizeInFrames() + samplesPerPacket);
        }

        @Override
        public void close() {
            // Immediately drop all pending data
            track.pause();
            track.flush();

            track.release();
        }
    }
}
