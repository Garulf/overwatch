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
        int write(short[] samples);

        void close();
    }

    private static final long REOPEN_INTERVAL_MS = 1000;

    private final Supplier<Track> opener;
    private volatile Track track;
    private boolean recovering;
    private long nextReopenMs = Long.MIN_VALUE;

    /** The opener returns null when no track can be opened. */
    public RecoveringTrack(Supplier<Track> opener) {
        this.opener = opener;
    }

    public synchronized boolean open() {
        track = opener.get();
        recovering = track != null;
        return recovering;
    }

    public void write(short[] samples, long nowMs) {
        Track current = track;
        if (current == null || current.write(samples) == AudioTrack.ERROR_DEAD_OBJECT) {
            reopen(nowMs);
        }
    }

    private synchronized void reopen(long nowMs) {
        if (!recovering || nowMs < nextReopenMs) {
            return;
        }

        LimeLog.warning("Audio track died, opening another");
        nextReopenMs = nowMs + REOPEN_INTERVAL_MS;
        closeTrack();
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
