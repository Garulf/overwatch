package com.limelight.binding.audio;

/**
 * Picks the audio packets to skip so that sound held up by the network does not stay late.
 * Only the lowest backlog in a window counts, because jitter raises the others without adding lasting delay.
 * What piled up while the network stalled is kept up to a limit, because it covers the next stall.
 */
public final class AudioLagPolicy {
    private static final int MAX_PENDING_MS = 80;
    private static final int TOLERATED_PENDING_MS = 20;
    private static final long WINDOW_MS = 2000;

    private boolean started;
    private long windowStartMs;
    private int lowestPendingMs;

    public boolean shouldSkip(int pendingMs, long nowMs) {
        return lagsForWholeWindow(pendingMs, nowMs) || pendingMs >= MAX_PENDING_MS;
    }

    private boolean lagsForWholeWindow(int pendingMs, long nowMs) {
        if (!started) {
            started = true;
            startWindow(pendingMs, nowMs);
            return false;
        }

        lowestPendingMs = Math.min(lowestPendingMs, pendingMs);
        if (nowMs - windowStartMs < WINDOW_MS) {
            return false;
        }

        boolean lagging = lowestPendingMs > TOLERATED_PENDING_MS;
        startWindow(pendingMs, nowMs);
        return lagging;
    }

    private void startWindow(int pendingMs, long nowMs) {
        windowStartMs = nowMs;
        lowestPendingMs = pendingMs;
    }
}
