package com.limelight.binding.video;

import java.util.Arrays;

/**
 * How decoded frames met the display. A frame's slack is the time from when it was ready until the display took it, so
 * a frame that was a little too late has almost a whole refresh of it.
 */
public final class FrameTiming {
    private static final int EARLY_PERCENT = 10;
    private static final int LATE_PERCENT = 90;

    /** What the PC aims to keep before the display takes a frame, unless the slack varies a lot. */
    private static final long HOST_MARGIN_NANOS = 2_000_000;

    public final int frames;
    public final long periodNanos;
    public final long averageWaitNanos;
    /** The slack of the frames closest to being late. Negative when they were. */
    public final long leadNanos;
    public final long spreadNanos;

    private FrameTiming(int frames, long periodNanos, long averageWaitNanos, long leadNanos, long spreadNanos) {
        this.frames = frames;
        this.periodNanos = periodNanos;
        this.averageWaitNanos = averageWaitNanos;
        this.leadNanos = leadNanos;
        this.spreadNanos = spreadNanos;
    }

    /** The display takes frames at takenNanos and every periodNanos before and after it. */
    public static FrameTiming of(long[] readyNanos, long takenNanos, long periodNanos, long windowNanos) {
        long[] slack = new long[readyNanos.length];
        long total = 0;
        for (int i = 0; i < slack.length; i++) {
            slack[i] = Math.floorMod(takenNanos - readyNanos[i], periodNanos);
            total += slack[i];
        }
        Arrays.sort(slack);

        long origin = startOfCluster(slack, periodNanos);
        long[] fromOrigin = new long[slack.length];
        for (int i = 0; i < slack.length; i++) {
            fromOrigin[i] = Math.floorMod(slack[i] - origin, periodNanos);
        }
        Arrays.sort(fromOrigin);

        long early = percentile(fromOrigin, EARLY_PERCENT);
        long spread = percentile(fromOrigin, LATE_PERCENT) - early;
        long lead = origin + early;
        if (hasFrameForEveryRefresh(slack.length, periodNanos, windowNanos)) {
            lead -= extraRoom(spread, periodNanos);
        }
        return new FrameTiming(slack.length, periodNanos, total / slack.length, nearestToZero(lead, periodNanos), spread);
    }

    /** False when the frames came at no particular time, which leaves nothing to aim at. */
    public boolean isSteady() {
        return spreadNanos <= periodNanos / 2;
    }

    /** Slack goes around in a circle. The widest gap in it is where the frames that belong together start and end. */
    private static long startOfCluster(long[] sorted, long periodNanos) {
        long start = sorted[0];
        long widest = sorted[0] + periodNanos - sorted[sorted.length - 1];
        for (int i = 1; i < sorted.length; i++) {
            long gap = sorted[i] - sorted[i - 1];
            if (gap > widest) {
                widest = gap;
                start = sorted[i];
            }
        }
        return start;
    }

    private static long percentile(long[] sorted, int percent) {
        return sorted[(sorted.length - 1) * percent / 100];
    }

    /** Then a late frame meets the next one at the same refresh, and only one of them is shown. */
    private static boolean hasFrameForEveryRefresh(int frames, long periodNanos, long windowNanos) {
        return frames * periodNanos * 10 >= windowNanos * 9;
    }

    /** Asks the PC to keep frames further from being late, as long as they all still fit in half a refresh. */
    private static long extraRoom(long spread, long periodNanos) {
        long hostTarget = Math.min(Math.max(HOST_MARGIN_NANOS, spread / 4), periodNanos / 3);
        return Math.min(spread / 4, Math.max(0, periodNanos / 2 - spread - hostTarget));
    }

    private static long nearestToZero(long nanos, long periodNanos) {
        long wrapped = Math.floorMod(nanos, periodNanos);
        return wrapped > periodNanos / 2 ? wrapped - periodNanos : wrapped;
    }
}
