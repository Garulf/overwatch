package com.limelight.binding.video;

import java.util.Arrays;

/** When the latest frames came out of the decoder. One thread adds them while another takes them. */
public final class ReadyTimes {
    /** Enough for half a second at 240 fps. */
    public static final int LIMIT = 128;

    private final long[] times = new long[LIMIT];
    private int count;

    public synchronized void add(long nanos) {
        if (count < LIMIT) {
            times[count++] = nanos;
        }
    }

    public synchronized long[] take() {
        long[] taken = Arrays.copyOf(times, count);
        count = 0;
        return taken;
    }
}
