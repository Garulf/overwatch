package com.limelight.binding.audio;

import android.media.AudioTrack;

import com.limelight.LimeLog;

import java.util.function.Supplier;

/**
 * An audio track that is replaced when Android kills it, for example after a change of audio route.
 * Only the audio thread writes. Other threads may stop or close it at any time.
 */
public final class RecoveringTrack {
    public interface Track {
        /** Returns what {@link AudioTrack#write(short[], int, int)} does. */
        int write(short[] samples, int count);

        int underruns();

        void addPacketOfBuffering();

        void close();
    }

    private static final long REOPEN_INTERVAL_MS = 1000;
    private static final long SAMPLE_INTERVAL_MS = 500;
    private static final int MAX_FAILED_WRITES = 3;

    private final Supplier<Track> opener;
    private volatile Track track;
    private boolean recovering;
    private long nextReopenMs = Long.MIN_VALUE;
    private long nextSampleMs;
    private int failedWrites;
    private int lastUnderruns;
    private boolean starved;
    private boolean adjusted;
    private volatile int underruns;
    private volatile int shortWrites;
    private volatile int errors;

    /** The opener returns null when no track can be opened. */
    public RecoveringTrack(Supplier<Track> opener) {
        this.opener = opener;
    }

    public synchronized boolean open() {
        track = opener.get();
        recovering = track != null;
        return recovering;
    }

    public void write(short[] samples, int count, long nowMs) {
        Track current = track;
        if (current == null) {
            reopen(nowMs);
            return;
        }

        int written = current.write(samples, count);
        if (written < 0) errors++;
        else if (written < count) shortWrites++;

        if (written <= 0) {
            if (written == AudioTrack.ERROR_DEAD_OBJECT || ++failedWrites >= MAX_FAILED_WRITES) {
                reopen(nowMs);
            }
            return;
        }
        failedWrites = 0;
        if (nowMs >= nextSampleMs) {
            checkBuffer(current, nowMs);
        }
    }

    private synchronized void checkBuffer(Track current, long nowMs) {
        if (!recovering || track != current) return;
        nextSampleMs = nowMs + SAMPLE_INTERVAL_MS;
        int count = current.underruns();
        int delta = Math.max(0, count - lastUnderruns);
        underruns += delta;
        lastUnderruns = count;
        if (!adjusted && starved && delta > 0) {
            adjusted = true;
            current.addPacketOfBuffering();
        }
        starved = delta > 0;
    }

    public String stats() {
        return "Audio underruns: " + underruns + " · short writes: " + shortWrites + " · errors: " + errors;
    }

    private synchronized void reopen(long nowMs) {
        if (!recovering || nowMs < nextReopenMs) {
            return;
        }

        LimeLog.warning("Audio track stopped accepting audio, opening another");
        nextReopenMs = nowMs + REOPEN_INTERVAL_MS;
        closeTrack();
        failedWrites = 0;
        lastUnderruns = 0;
        adjusted = starved = false;
        nextSampleMs = nowMs + SAMPLE_INTERVAL_MS;
        track = opener.get();
    }

    public synchronized void stopRecovering() {
        recovering = false;
    }

    public synchronized void close() {
        recovering = false;
        closeTrack();
    }

    private void closeTrack() {
        if (track != null) {
            track.close();
            track = null;
        }
    }
}
