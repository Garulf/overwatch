package com.limelight.binding.video;

/**
 * Picks the timestamps to release frames with. Android shows only the newest of the frames that are due at a refresh, so
 * the second frame to be ready within one is kept for the next. All others are due at once.
 */
public final class RefreshSlots {
    /** Without an empty refresh to catch up in, frames would stay late. Then one is given up. */
    private static final int MOST_HELD_IN_A_ROW = 8;

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long LONGEST_FORECAST_NANOS = 2 * NANOS_PER_SECOND;

    private final int framesPerSecond;
    private long takenDeadlineNanos;
    private boolean started;
    private int heldInARow;

    public RefreshSlots(int framesPerSecond) {
        this.framesPerSecond = framesPerSecond;
    }

    /** The refresh is a recent one, or null when it isn't known. */
    public long timestampFor(long nowNanos, Refresh refresh) {
        if (!canHold(nowNanos, refresh)) {
            started = false;
            return nowNanos;
        }

        long nextNanos = refresh.nextDeadlineNanos(nowNanos);
        long aheadNanos = takenDeadlineNanos - nextNanos;
        long halfPeriodNanos = refresh.periodNanos / 2;
        if (!started || aheadNanos < -halfPeriodNanos) {
            started = true;
            takenDeadlineNanos = nextNanos;
            heldInARow = 0;
            return nowNanos;
        }

        boolean frameAlreadyHeld = aheadNanos > halfPeriodNanos;
        if (!frameAlreadyHeld) {
            if (heldInARow == MOST_HELD_IN_A_ROW) {
                heldInARow = 0;
                return nowNanos;
            }
            takenDeadlineNanos = nextNanos + refresh.periodNanos;
        }
        heldInARow = Math.min(heldInARow + 1, MOST_HELD_IN_A_ROW);
        return takenDeadlineNanos + (refresh.shownNanos - refresh.deadlineNanos) - halfPeriodNanos;
    }

    private boolean canHold(long nowNanos, Refresh refresh) {
        return refresh != null
                && Math.abs(nowNanos - refresh.deadlineNanos) < LONGEST_FORECAST_NANOS
                && framesPerSecond * refresh.periodNanos <= NANOS_PER_SECOND * 21 / 20;
    }
}
