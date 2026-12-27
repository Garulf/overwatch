package com.limelight.binding.video;

/** Remembers when the latest frames left the decoder, to find out how long they took to reach the screen. */
final class ScreenTimes {
    static final int REMEMBERED = 128;
    static final long UNKNOWN = -1;

    /**
     * Android reports what the display did at least 100 ms after a frame was due. A device without such reports gets the
     * time it asked for right away instead.
     */
    private static final long EARLIEST_REPORT_NANOS = 50_000_000;

    private final long[] frames = new long[REMEMBERED];
    private final long[] readyNanos = new long[REMEMBERED];
    private int next;

    synchronized void frameReady(long frameUs, long nowNanos) {
        frames[next] = frameUs;
        readyNanos[next] = nowNanos;
        next = (next + 1) % REMEMBERED;
    }

    synchronized long shownAfterMs(long frameUs, long shownNanos, long nowNanos) {
        if (nowNanos - shownNanos < EARLIEST_REPORT_NANOS) {
            return UNKNOWN;
        }
        for (int i = 0; i < REMEMBERED; i++) {
            if (frames[i] == frameUs) {
                return Math.max(0, (shownNanos - readyNanos[i]) / 1_000_000);
            }
        }
        return UNKNOWN;
    }
}
