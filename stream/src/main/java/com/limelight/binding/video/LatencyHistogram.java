package com.limelight.binding.video;

import java.util.concurrent.atomic.AtomicIntegerArray;

/** Counts times in steps of a millisecond, so percentiles take a fixed amount of memory. Any thread may record. */
public final class LatencyHistogram {
    public static final int LONGEST_MS = 250;

    private final AtomicIntegerArray counts = new AtomicIntegerArray(LONGEST_MS + 1);

    public void record(long ms) {
        counts.incrementAndGet((int) Math.max(0, Math.min(ms, LONGEST_MS)));
    }

    public void add(LatencyHistogram other) {
        for (int ms = 0; ms <= LONGEST_MS; ms++) {
            counts.addAndGet(ms, other.counts.get(ms));
        }
    }

    public void clear() {
        for (int ms = 0; ms <= LONGEST_MS; ms++) {
            counts.set(ms, 0);
        }
    }

    public boolean isEmpty() {
        return total() == 0;
    }

    /** Anything longer than LONGEST_MS counts as LONGEST_MS. */
    public int percentile(int percent) {
        long total = total();
        if (total == 0) {
            return 0;
        }

        long rank = Math.max(1, (total * percent + 99) / 100);
        long seen = 0;
        for (int ms = 0; ms < LONGEST_MS; ms++) {
            seen += counts.get(ms);
            if (seen >= rank) {
                return ms;
            }
        }
        return LONGEST_MS;
    }

    public String summary() {
        return "p50/p95/p99: " + shown(50) + "/" + shown(95) + "/" + shown(99) + " ms";
    }

    private String shown(int percent) {
        int ms = percentile(percent);
        return ms == LONGEST_MS ? LONGEST_MS + "+" : String.valueOf(ms);
    }

    private long total() {
        long total = 0;
        for (int ms = 0; ms <= LONGEST_MS; ms++) {
            total += counts.get(ms);
        }
        return total;
    }
}
