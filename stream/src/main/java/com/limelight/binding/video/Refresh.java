package com.limelight.binding.video;

/** One refresh of the display. The others follow it at a fixed distance. */
public final class Refresh {
    /** When a frame has to be there to be shown at this refresh. */
    public final long deadlineNanos;
    public final long shownNanos;
    public final long periodNanos;

    public Refresh(long deadlineNanos, long shownNanos, long periodNanos) {
        this.deadlineNanos = deadlineNanos;
        this.shownNanos = shownNanos;
        this.periodNanos = periodNanos;
    }

    long nextDeadlineNanos(long nowNanos) {
        return nowNanos + Math.floorMod(deadlineNanos - nowNanos, periodNanos);
    }
}
